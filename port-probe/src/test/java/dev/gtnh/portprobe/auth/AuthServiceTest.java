package dev.gtnh.portprobe.auth;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.webaccount.AccountCrypto;

public class AuthServiceTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();
    static final UUID PLAYER = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
    static final String PASSWORD = "测试 password 123";
    static final AuthService.Options OPTIONS = new AuthService.Options("");

    static JsonObject info(AuthService service, UUID player) throws Exception {
        JsonObject input = new JsonObject();
        input.addProperty("action", "info");
        return new JsonParser().parse(service.game(player, "TestPlayer", input.toString()))
            .getAsJsonObject();
    }

    static JsonObject save(JsonObject info, String name, String password) throws Exception {
        AccountCrypto.Keys keys = AccountCrypto.keys(
            password.toCharArray(),
            info.get("worldSalt")
                .getAsString(),
            info.get("salt")
                .getAsString(),
            AccountCrypto.ACCOUNT_ITERATIONS);
        try {
            JsonObject input = new JsonObject();
            input.addProperty("action", "save");
            input.addProperty(
                "request",
                info.get("request")
                    .getAsString());
            input.addProperty("username", name);
            input.addProperty(
                "salt",
                info.get("salt")
                    .getAsString());
            input.addProperty("storedKey", AccountCrypto.base64(keys.storedKey));
            input.addProperty("serverKey", AccountCrypto.base64(keys.serverKey));
            input.addProperty("uuid", "ffffffff-ffff-ffff-ffff-ffffffffffff");
            return input;
        } finally {
            keys.clear();
        }
    }

    static void register(AuthService service, UUID player, String name) throws Exception {
        assertEquals(
            "{\"ok\":true}",
            service.game(player, "TestPlayer", save(info(service, player), name, PASSWORD).toString()));
    }

    static String proof(AuthService service, AuthService.Attempt attempt, String password) throws Exception {
        AccountCrypto.Keys keys = AccountCrypto.keys(
            password.toCharArray(),
            service.store.worldSalt,
            attempt.serverFirst.split(",")[1].substring(2),
            AccountCrypto.ACCOUNT_ITERATIONS);
        try {
            return AccountCrypto.proof(keys, attempt.first, attempt.serverFirst);
        } finally {
            keys.clear();
        }
    }

    private AuthService service(AtomicLong clock) throws Exception {
        return new AuthService(
            OPTIONS,
            new AccountStore(
                temporary.newFolder()
                    .toPath()),
            clock::get);
    }

    private static void reject(String code, Throwing action) throws Exception {
        try {
            action.run();
            fail("Expected " + code);
        } catch (IllegalArgumentException expected) {
            assertEquals(code, expected.getMessage());
        }
    }

    private interface Throwing {

        void run() throws Exception;
    }

    @Test
    public void scramMatchesRfc7677PublishedVector() throws Exception {
        String first = "n=user,r=rOprNGfwEbeRWgbNEkqO";
        String server = "r=rOprNGfwEbeRWgbNEkqO%hvYDpWUa2RaTCAfuxFIlj)hNlF$k0,s=W22ZaJ0SNY7soEsUEjb6gQ==,i=4096";
        PBEKeySpec spec = new PBEKeySpec(
            "pencil".toCharArray(),
            Base64.getDecoder()
                .decode("W22ZaJ0SNY7soEsUEjb6gQ=="),
            4096,
            256);
        AccountCrypto.Keys keys = AccountCrypto.scramKeys(
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .getEncoded());
        assertEquals("dHzbZapWIk4jUhN+Ute9ytag9zjfMHgsqmmiz7AndVQ=", AccountCrypto.proof(keys, first, server));
        assertEquals(
            "6rriTRBi23WpRR/wtup+mMhUZUn/dB5nLTJRsjl95G4=",
            AccountCrypto.serverProof(keys.serverKey, first, server));
        assertTrue(AccountCrypto.verify(keys.storedKey, first, server, AccountCrypto.proof(keys, first, server)));
        keys.clear();
        spec.clearPassword();
    }

    @Test
    public void bindsActualGameUuidAndPersistsWorldSaltAcrossRestart() throws Exception {
        AuthService service = service(new AtomicLong(1000));
        register(service, PLAYER, "player");
        AccountStore restarted = new AccountStore(
            service.store.file.getParent()
                .getParent());
        assertEquals(service.store.worldSalt, restarted.worldSalt);
        assertEquals(PLAYER, restarted.accounts.get("player").uuid);
        assertNotEquals(
            service.store.worldSalt,
            new AccountStore(
                temporary.newFolder()
                    .toPath()).worldSalt);
        String persisted = new String(Files.readAllBytes(service.store.file), StandardCharsets.UTF_8);
        assertFalse(persisted.contains(PASSWORD));
        assertFalse(persisted.contains("clientKey"));
        assertFalse(persisted.contains("password"));
    }

    @Test
    public void rejectsReplayWrongBrowserWrongPasswordAndExpiredChallenge() throws Exception {
        AtomicLong clock = new AtomicLong(1000);
        AuthService service = service(clock);
        register(service, PLAYER, "player");
        AuthService.Attempt first = service.begin("player", AccountCrypto.random(), "ip", "");
        String proof = proof(service, first, PASSWORD);
        reject("login_failed", () -> service.finish(first.id, "wrong", "ip", proof, ""));
        AuthService.Login login = service.finish(first.id, first.browser, "ip", proof, "");
        assertEquals(PLAYER, login.session.uuid);
        reject("login_failed", () -> service.finish(first.id, first.browser, "ip", proof, ""));
        AuthService.Attempt next = service.begin("player", AccountCrypto.random(), "ip", "");
        reject("login_failed", () -> service.finish(next.id, next.browser, "ip", proof, ""));
        AuthService.Attempt wrong = service.begin("player", AccountCrypto.random(), "ip", "");
        reject(
            "login_failed",
            () -> service.finish(wrong.id, wrong.browser, "ip", proof(service, wrong, "wrong password"), ""));
        AuthService.Attempt expired = service.begin("player", AccountCrypto.random(), "ip", "");
        clock.addAndGet(AuthService.PENDING_TTL);
        reject("login_failed", () -> service.finish(expired.id, expired.browser, "ip", proof, ""));
        assertFalse(service.logout(login.session.token, "wrong"));
        assertTrue(service.logout(login.session.token, login.session.csrf));
        assertNull(service.session(login.session.token));
    }

    @Test
    public void gameResetsForgottenPasswordWithoutOldProofAndRevokesSessionsAndPendingLogins() throws Exception {
        AuthService service = service(new AtomicLong(1000));
        register(service, PLAYER, "player");
        AuthService.Attempt loginAttempt = service.begin("player", AccountCrypto.random(), "ip", "");
        AuthService.Session session = service
            .finish(loginAttempt.id, loginAttempt.browser, "ip", proof(service, loginAttempt, PASSWORD), "").session;
        AuthService.Attempt outstanding = service.begin("player", AccountCrypto.random(), "ip", "");
        String worldSalt = service.store.worldSalt;
        String previousSalt = service.store.accounts.get("player").salt;
        JsonObject update = save(info(service, PLAYER), "player", "new password 456");
        assertFalse(update.has("oldProof"));
        service.game(PLAYER, "TestPlayer", update.toString());
        assertEquals(worldSalt, service.store.worldSalt);
        assertNotEquals(previousSalt, service.store.accounts.get("player").salt);
        assertNull(service.session(session.token));
        reject(
            "login_failed",
            () -> service.finish(outstanding.id, outstanding.browser, "ip", proof(service, outstanding, PASSWORD), ""));
        reject("request_expired", () -> service.game(PLAYER, "TestPlayer", update.toString()));
        AuthService.Attempt oldPassword = service.begin("player", AccountCrypto.random(), "ip", "");
        reject(
            "login_failed",
            () -> service.finish(oldPassword.id, oldPassword.browser, "ip", proof(service, oldPassword, PASSWORD), ""));
        AuthService.Attempt fresh = service.begin("player", AccountCrypto.random(), "ip", "");
        assertNotNull(
            service.finish(fresh.id, fresh.browser, "ip", proof(service, fresh, "new password 456"), "").session);
        AuthService restarted = new AuthService(
            OPTIONS,
            new AccountStore(
                service.store.file.getParent()
                    .getParent()),
            () -> 1000);
        AuthService.Attempt persisted = restarted.begin("player", AccountCrypto.random(), "ip", "");
        assertEquals(
            PLAYER,
            restarted.finish(
                persisted.id,
                persisted.browser,
                "ip",
                proof(restarted, persisted, "new password 456"),
                "").session.uuid);
    }

    @Test
    public void cannotClaimAnotherPlayersNameOrUseOtherPlayersRegistrationRequest() throws Exception {
        AuthService service = service(new AtomicLong(1000));
        register(service, PLAYER, "player");
        UUID other = UUID.randomUUID();
        JsonObject request = save(info(service, other), "player", PASSWORD);
        reject("username_taken", () -> service.game(other, "Other", request.toString()));
        JsonObject request2 = save(info(service, other), "other", PASSWORD);
        reject("request_expired", () -> service.game(PLAYER, "TestPlayer", request2.toString()));
        assertEquals(1, service.store.accounts.size());
        JsonObject reset = save(info(service, PLAYER), "player", "new password 456");
        reject("request_expired", () -> service.game(other, "Other", reset.toString()));
        assertEquals("{\"ok\":true}", service.game(PLAYER, "TestPlayer", reset.toString()));
        assertEquals(PLAYER, service.store.accounts.get("player").uuid);
    }

    @Test
    public void passwordResetRequiresFreshGameRequestAndCannotRenameBoundAccount() throws Exception {
        AtomicLong clock = new AtomicLong(1000);
        AuthService service = service(clock);
        register(service, PLAYER, "player");
        JsonObject reset = save(info(service, PLAYER), "player", "new password 456");
        clock.addAndGet(AuthService.PENDING_TTL);
        reject("request_expired", () -> service.game(PLAYER, "TestPlayer", reset.toString()));
        JsonObject renamed = save(info(service, PLAYER), "different", "new password 456");
        reject("already_registered", () -> service.game(PLAYER, "TestPlayer", renamed.toString()));
        assertEquals(1, service.store.accounts.size());
        AuthService.Attempt unchanged = service.begin("player", AccountCrypto.random(), "ip", "");
        assertNotNull(service.finish(unchanged.id, unchanged.browser, "ip", proof(service, unchanged, PASSWORD), ""));
    }

    @Test
    public void differentWorldsProduceDifferentKeysAndRateLimitIsBoundedAndExpires() throws Exception {
        AtomicLong clock = new AtomicLong(1000);
        AuthService a = service(clock);
        AuthService b = service(clock);
        String salt = AccountCrypto.random();
        AccountCrypto.Keys ka = AccountCrypto
            .keys(PASSWORD.toCharArray(), a.store.worldSalt, salt, AccountCrypto.ACCOUNT_ITERATIONS);
        AccountCrypto.Keys kb = AccountCrypto
            .keys(PASSWORD.toCharArray(), b.store.worldSalt, salt, AccountCrypto.ACCOUNT_ITERATIONS);
        assertFalse(MessageDigest.isEqual(ka.storedKey, kb.storedKey));
        ka.clear();
        kb.clear();
        for (int i = 0; i < 10; i++) a.begin("unknown", AccountCrypto.random(), "ip", "");
        reject("rate_limited", () -> a.begin("unknown", AccountCrypto.random(), "ip", ""));
        clock.addAndGet(60000);
        assertNotNull(a.begin("unknown", AccountCrypto.random(), "ip", ""));
    }

    @Test
    public void corruptAccountFileDoesNotSilentlyRegenerateSaltOrEraseAccounts() throws Exception {
        Path world = temporary.newFolder()
            .toPath();
        AccountStore store = new AccountStore(world);
        Files.write(store.file, "corrupt".getBytes(StandardCharsets.UTF_8));
        try {
            new AccountStore(world);
            fail("Corrupt store accepted");
        } catch (java.io.IOException expected) {
            assertEquals("corrupt", new String(Files.readAllBytes(store.file), StandardCharsets.UTF_8));
        }
    }
}
