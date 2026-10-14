package dev.gtnh.portprobe.auth;

import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

import com.google.gson.JsonObject;

import dev.gtnh.webaccount.AccountCrypto;
import dev.gtnh.webaccount.WebAddress;

final class AuthService {

    static final String SESSION_COOKIE = "__Host-SPSession";
    static final String PENDING_COOKIE = "__Host-SPLogin";
    static final String REMEMBER_COOKIE = "__Host-SPRemember";
    static final long PENDING_TTL = 120000;
    static final long SESSION_TTL = 24 * 60 * 60 * 1000L;
    static final long REMEMBER_TTL = 7 * 24 * 60 * 60 * 1000L;
    static final int LIMIT = 256;

    static final class Options {

        final String publicUrl;

        Options(String publicUrl) {
            this.publicUrl = publicUrl.trim()
                .isEmpty() ? "" : WebAddress.httpsOrigin(publicUrl.trim());
        }
    }

    static final class Attempt {

        final String id = token();
        final String browser = token();
        final String replacementSalt = AccountCrypto.random();
        final AccountStore.Account account;
        final String first;
        final String serverFirst;
        final long expires;
        final String source;

        Attempt(AccountStore.Account account, String first, String serverFirst, long expires, String source) {
            this.account = account;
            this.first = first;
            this.serverFirst = serverFirst;
            this.expires = expires;
            this.source = source;
        }
    }

    static final class Session {

        final String token = token();
        final String csrf = token();
        final UUID uuid;
        final String username;
        final String playerName;
        final String revision;
        final long expires;

        Session(AccountStore.Account account, long expires) {
            uuid = account.uuid;
            username = account.username;
            playerName = account.playerName;
            revision = account.revision;
            this.expires = expires;
        }

        String rememberHash = "";
    }

    private final LongSupplier clock;
    final Options options;
    final AccountStore store;
    private final Map<String, Attempt> attempts = new HashMap<>();
    private final Map<String, Attempt> gameAttempts = new HashMap<>();
    private final Map<String, Session> sessions = new HashMap<>();
    private final Map<String, Bucket> rates = new HashMap<>();
    private boolean closed;

    private static final class Bucket {

        final long until;
        int used;

        Bucket(long until) {
            this.until = until;
        }
    }

    AuthService(Options options, AccountStore store, LongSupplier clock) {
        this.options = options;
        this.store = store;
        this.clock = clock;
    }

    private static String token() {
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(AccountCrypto.decode(AccountCrypto.random()));
    }

    private void prune() {
        long now = clock.getAsLong();
        attempts.values()
            .removeIf(a -> a.expires <= now);
        gameAttempts.values()
            .removeIf(a -> a.expires <= now);
        sessions.values()
            .removeIf(s -> s.expires <= now);
        rates.values()
            .removeIf(b -> b.until <= now);
    }

    private void ready() {
        if (closed) throw new IllegalArgumentException("login_closed");
        prune();
    }

    private void limit(String key, int maximum) {
        ready();
        Bucket bucket = rates.get(key);
        if (bucket == null) {
            if (rates.size() >= 2048) throw new IllegalArgumentException("login_busy");
            bucket = new Bucket(clock.getAsLong() + 60000);
            rates.put(key, bucket);
        }
        if (++bucket.used > maximum) throw new IllegalArgumentException("rate_limited");
    }

    synchronized Attempt begin(String username, String nonce, String source, String previousBrowser) {
        username = AccountCrypto.username(username);
        limit("ip:" + source, 30);
        limit("name:" + username, 10);
        if (!previousBrowser.isEmpty()) attempts.values()
            .removeIf(a -> a.browser.equals(previousBrowser));
        if (attempts.size() >= LIMIT) throw new IllegalArgumentException("login_busy");
        AccountStore.Account account = store.accounts.get(username);
        String salt = account == null ? AccountCrypto.random() : account.salt;
        String first = AccountCrypto.first(username, nonce);
        Attempt result = new Attempt(
            account,
            first,
            AccountCrypto.serverFirst(first, salt, AccountCrypto.ACCOUNT_ITERATIONS),
            clock.getAsLong() + PENDING_TTL,
            source);
        attempts.put(result.id, result);
        return result;
    }

    static final class Login {

        final Session session;
        final String serverProof;
        final String rememberCode;

        Login(Session session, String serverProof, String rememberCode) {
            this.session = session;
            this.serverProof = serverProof;
            this.rememberCode = rememberCode;
        }
    }

    synchronized Login finish(String id, String browser, String source, String proof, String previousSession)
        throws Exception {
        return finish(id, browser, source, proof, previousSession, false, "");
    }

    synchronized Login finish(String id, String browser, String source, String proof, String previousSession,
        boolean remember, String previousRemember) throws Exception {
        ready();
        Attempt attempt = attempts.get(id);
        if (attempt == null || !equal(attempt.browser, browser) || !attempt.source.equals(source))
            throw new IllegalArgumentException("login_failed");
        attempts.remove(id);
        if (attempt.account == null || store.accounts.get(attempt.account.username) != attempt.account
            || !AccountCrypto
                .verify(AccountCrypto.decode(attempt.account.storedKey), attempt.first, attempt.serverFirst, proof))
            throw new IllegalArgumentException("login_failed");
        if (sessions.size() >= LIMIT && !sessions.containsKey(previousSession))
            throw new IllegalArgumentException("login_busy");
        Session session = new Session(attempt.account, clock.getAsLong() + SESSION_TTL);
        String rememberCode = remember ? token() : "";
        Map<String, AccountStore.Remembered> credentials = validRemembered();
        credentials.remove(rememberHash(previousRemember));
        Session previous = sessions.get(previousSession);
        if (previous != null) credentials.remove(previous.rememberHash);
        if (remember) {
            if (credentials.size() >= 4096) throw new IllegalArgumentException("login_busy");
            session.rememberHash = rememberHash(rememberCode);
            credentials.put(
                session.rememberHash,
                new AccountStore.Remembered(session.rememberHash, attempt.account, clock.getAsLong() + REMEMBER_TTL));
        }
        if (remember || !credentials.equals(store.remembered)) store.remember(credentials);
        sessions.remove(previousSession);
        sessions.put(session.token, session);
        return new Login(
            session,
            AccountCrypto
                .serverProof(AccountCrypto.decode(attempt.account.serverKey), attempt.first, attempt.serverFirst),
            rememberCode);
    }

    static final class Resume {

        final Session session;
        final String rememberCode;

        Resume(Session session, String rememberCode) {
            this.session = session;
            this.rememberCode = rememberCode;
        }
    }

    private static String rememberHash(String code) throws Exception {
        if (!code.matches("[A-Za-z0-9_-]{43}")) return "";
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(AccountCrypto.hash(AccountCrypto.bytes(code)));
    }

    private boolean valid(AccountStore.Remembered entry) {
        AccountStore.Account account = store.accounts.get(entry.username);
        return entry.expires > clock.getAsLong() && account != null
            && account.uuid.equals(entry.uuid)
            && account.revision.equals(entry.revision);
    }

    private Map<String, AccountStore.Remembered> validRemembered() {
        Map<String, AccountStore.Remembered> result = new java.util.LinkedHashMap<>(store.remembered);
        result.values()
            .removeIf(entry -> !valid(entry));
        return result;
    }

    synchronized Resume resume(String code, String source, String previousSession) throws Exception {
        Session existing = session(previousSession);
        if (code.isEmpty()) return new Resume(existing, "");
        limit("resume:" + source, 60);
        String hash = rememberHash(code);
        AccountStore.Remembered entry = store.remembered.get(hash);
        if (entry == null || !valid(entry)) return new Resume(existing, "");
        if (existing == null && sessions.size() >= LIMIT) throw new IllegalArgumentException("login_busy");
        AccountStore.Account account = store.accounts.get(entry.username);
        Map<String, AccountStore.Remembered> credentials = validRemembered();
        credentials.put(hash, new AccountStore.Remembered(hash, account, clock.getAsLong() + REMEMBER_TTL));
        // Persist the rolling deadline before authenticating. Stable credentials allow concurrent tabs.
        store.remember(credentials);
        if (existing == null || !existing.uuid.equals(entry.uuid)) {
            sessions.remove(previousSession);
            existing = new Session(account, clock.getAsLong() + SESSION_TTL);
            sessions.put(existing.token, existing);
        }
        existing.rememberHash = hash;
        return new Resume(existing, code);
    }

    synchronized Session session(String token) {
        ready();
        Session session = sessions.get(token);
        if (session != null) {
            AccountStore.Account account = store.accounts.get(session.username);
            if (account == null || !account.revision.equals(session.revision)) {
                sessions.remove(token);
                return null;
            }
        }
        return session;
    }

    static boolean equal(String a, String b) {
        return !a.isEmpty() && MessageDigest.isEqual(AccountCrypto.bytes(a), AccountCrypto.bytes(b));
    }

    synchronized boolean logout(String token, String csrf) throws Exception {
        return logout(token, csrf, "");
    }

    synchronized boolean logout(String token, String csrf, String rememberCode) throws Exception {
        Session session = session(token);
        if (session == null || !equal(session.csrf, csrf)) return false;
        Map<String, AccountStore.Remembered> credentials = validRemembered();
        credentials.remove(session.rememberHash);
        String hash = rememberHash(rememberCode);
        AccountStore.Remembered entry = credentials.get(hash);
        if (entry != null && entry.uuid.equals(session.uuid)) credentials.remove(hash);
        if (!credentials.equals(store.remembered)) store.remember(credentials);
        sessions.remove(token);
        sessions.values()
            .removeIf(s -> !s.rememberHash.isEmpty() && !credentials.containsKey(s.rememberHash));
        return true;
    }

    JsonObject challenge(Attempt attempt) {
        JsonObject result = base();
        result.addProperty("attempt", attempt.id);
        result.addProperty("first", attempt.first);
        result.addProperty("serverFirst", attempt.serverFirst);
        return result;
    }

    private JsonObject base() {
        JsonObject result = new JsonObject();
        result.addProperty("protocol", AccountCrypto.PROTOCOL);
        result.addProperty("worldSalt", store.worldSalt);
        result.addProperty("worldIterations", AccountCrypto.WORLD_ITERATIONS);
        result.addProperty("iterations", AccountCrypto.ACCOUNT_ITERATIONS);
        return result;
    }

    synchronized String game(UUID uuid, String playerName, String payload) throws Exception {
        limit("game:" + uuid, 12);
        if (payload.length() > 4096) throw new IllegalArgumentException("invalid_request");
        JsonObject input = new com.google.gson.JsonParser().parse(payload)
            .getAsJsonObject();
        String action = field(input, "action", 20);
        AccountStore.Account bound = store.byPlayer(uuid);
        if ("info".equals(action)) {
            gameAttempts.values()
                .removeIf(a -> a.source.equals(uuid.toString()));
            if (gameAttempts.size() >= LIMIT) throw new IllegalArgumentException("login_busy");
            Attempt attempt = new Attempt(bound, "", "", clock.getAsLong() + PENDING_TTL, uuid.toString());
            gameAttempts.put(attempt.id, attempt);
            JsonObject result = base();
            result.addProperty("request", attempt.id);
            result.addProperty("registered", bound != null);
            result.addProperty("username", bound == null ? "" : bound.username);
            result.addProperty("salt", attempt.replacementSalt);
            result.addProperty("origin", options.publicUrl);
            return result.toString();
        }
        if (!"save".equals(action)) throw new IllegalArgumentException("invalid_action");
        Attempt attempt = gameAttempts.get(field(input, "request", 100));
        if (attempt == null || !attempt.source.equals(uuid.toString()) || attempt.account != bound)
            throw new IllegalArgumentException("request_expired");
        gameAttempts.remove(attempt.id);
        String username = AccountCrypto.username(field(input, "username", 32));
        String salt = field(input, "salt", 100);
        if (!equal(attempt.replacementSalt, salt)) throw new IllegalArgumentException("invalid_salt");
        AccountStore.Account next = new AccountStore.Account(
            username,
            uuid,
            playerName,
            salt,
            field(input, "storedKey", 100),
            field(input, "serverKey", 100),
            AccountCrypto.random());
        store.put(next);
        sessions.values()
            .removeIf(s -> s.uuid.equals(uuid));
        attempts.values()
            .removeIf(a -> a.account != null && a.account.uuid.equals(uuid));
        return "{\"ok\":true}";
    }

    static String field(JsonObject input, String name, int limit) {
        if (!input.has(name) || !input.get(name)
            .isJsonPrimitive()
            || !input.get(name)
                .getAsJsonPrimitive()
                .isString())
            throw new IllegalArgumentException("invalid_request");
        String result = input.get(name)
            .getAsString();
        if (result.length() > limit) throw new IllegalArgumentException("invalid_request");
        return result;
    }

    synchronized void clear() {
        closed = true;
        attempts.clear();
        sessions.clear();
        gameAttempts.clear();
        rates.clear();
    }
}
