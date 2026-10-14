package dev.gtnh.portprobe.auth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.webaccount.AccountCrypto;

/** One account realm per save, never under the client-update directory. Corruption fails closed. */
final class AccountStore {

    static final class Account {

        final String username;
        final UUID uuid;
        final String playerName;
        final String salt;
        final String storedKey;
        final String serverKey;
        final String revision;

        Account(String username, UUID uuid, String playerName, String salt, String storedKey, String serverKey,
            String revision) {
            this.username = AccountCrypto.username(username);
            this.uuid = uuid;
            this.playerName = playerName;
            AccountCrypto.decode(salt);
            AccountCrypto.decode(storedKey);
            AccountCrypto.decode(serverKey);
            AccountCrypto.decode(revision);
            this.salt = salt;
            this.storedKey = storedKey;
            this.serverKey = serverKey;
            this.revision = revision;
        }
    }

    final Path file;
    final String worldSalt;
    final Map<String, Account> accounts = new LinkedHashMap<>();
    final Map<String, Remembered> remembered = new LinkedHashMap<>();

    static final class Remembered {

        final String hash;
        final String username;
        final UUID uuid;
        final String revision;
        final long expires;

        Remembered(String hash, Account account, long expires) {
            this(hash, account.username, account.uuid, account.revision, expires);
        }

        Remembered(String hash, String username, UUID uuid, String revision, long expires) {
            if (!hash.matches("[A-Za-z0-9_-]{43}") || expires <= 0)
                throw new IllegalArgumentException("invalid_remembered_login");
            AccountCrypto.decode(revision);
            this.hash = hash;
            this.username = AccountCrypto.username(username);
            this.uuid = uuid;
            this.revision = revision;
            this.expires = expires;
        }
    }

    AccountStore(Path world) throws IOException {
        file = world.resolve("data/singleport-web-accounts.json");
        if (Files.exists(file)) {
            try {
                if (Files.size(file) > 4 * 1024 * 1024) throw new IOException("account_store_too_large");
                JsonObject root = new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
                    .getAsJsonObject();
                if (root.get("version")
                    .getAsInt() != 1) throw new IOException("account_store_version");
                worldSalt = root.get("worldSalt")
                    .getAsString();
                AccountCrypto.decode(worldSalt);
                for (JsonElement element : root.getAsJsonArray("accounts")) {
                    JsonObject row = element.getAsJsonObject();
                    Account account = new Account(
                        row.get("username")
                            .getAsString(),
                        UUID.fromString(
                            row.get("uuid")
                                .getAsString()),
                        row.get("playerName")
                            .getAsString(),
                        row.get("salt")
                            .getAsString(),
                        row.get("storedKey")
                            .getAsString(),
                        row.get("serverKey")
                            .getAsString(),
                        row.get("revision")
                            .getAsString());
                    if (accounts.containsKey(account.username) || byPlayer(account.uuid) != null
                        || accounts.size() >= 4096) throw new IOException("duplicate_account");
                    accounts.put(account.username, account);
                }
                if (root.has("remembered")) for (JsonElement element : root.getAsJsonArray("remembered")) {
                    JsonObject row = element.getAsJsonObject();
                    Remembered entry = new Remembered(
                        row.get("hash")
                            .getAsString(),
                        row.get("username")
                            .getAsString(),
                        UUID.fromString(
                            row.get("uuid")
                                .getAsString()),
                        row.get("revision")
                            .getAsString(),
                        row.get("expires")
                            .getAsLong());
                    if (remembered.size() >= 4096 || remembered.put(entry.hash, entry) != null)
                        throw new IOException("duplicate_remembered_login");
                }
            } catch (RuntimeException error) {
                throw new IOException("invalid_account_store", error);
            }
        } else {
            worldSalt = AccountCrypto.random();
            save();
        }
    }

    Account byPlayer(UUID uuid) {
        for (Account account : accounts.values()) if (account.uuid.equals(uuid)) return account;
        return null;
    }

    void put(Account next) throws IOException {
        Account previous = accounts.get(next.username);
        if (previous != null && !previous.uuid.equals(next.uuid)) throw new IllegalArgumentException("username_taken");
        Account bound = byPlayer(next.uuid);
        if (bound != null && !bound.username.equals(next.username))
            throw new IllegalArgumentException("already_registered");
        if (previous == null && accounts.size() >= 4096) throw new IllegalArgumentException("account_limit");
        Map<String, Remembered> previousRemembered = new LinkedHashMap<>(remembered);
        accounts.put(next.username, next);
        remembered.values()
            .removeIf(entry -> entry.uuid.equals(next.uuid));
        try {
            save();
        } catch (IOException error) {
            if (previous == null) accounts.remove(next.username);
            else accounts.put(previous.username, previous);
            remembered.clear();
            remembered.putAll(previousRemembered);
            throw error;
        }
    }

    void remember(Map<String, Remembered> next) throws IOException {
        Map<String, Remembered> previous = new LinkedHashMap<>(remembered);
        remembered.clear();
        remembered.putAll(next);
        try {
            save();
        } catch (IOException error) {
            remembered.clear();
            remembered.putAll(previous);
            throw error;
        }
    }

    private void save() throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.addProperty("worldSalt", worldSalt);
        com.google.gson.JsonArray rows = new com.google.gson.JsonArray();
        for (Account account : accounts.values()) {
            JsonObject row = new JsonObject();
            row.addProperty("username", account.username);
            row.addProperty("uuid", account.uuid.toString());
            row.addProperty("playerName", account.playerName);
            row.addProperty("salt", account.salt);
            row.addProperty("storedKey", account.storedKey);
            row.addProperty("serverKey", account.serverKey);
            row.addProperty("revision", account.revision);
            rows.add(row);
        }
        root.add("accounts", rows);
        com.google.gson.JsonArray credentials = new com.google.gson.JsonArray();
        for (Remembered entry : remembered.values()) {
            JsonObject row = new JsonObject();
            row.addProperty("hash", entry.hash);
            row.addProperty("username", entry.username);
            row.addProperty("uuid", entry.uuid.toString());
            row.addProperty("revision", entry.revision);
            row.addProperty("expires", entry.expires);
            credentials.add(row);
        }
        root.add("remembered", credentials);
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "web-accounts-", ".tmp");
        try {
            byte[] bytes = root.toString()
                .getBytes(StandardCharsets.UTF_8);
            try (java.nio.channels.FileChannel output = java.nio.channels.FileChannel
                .open(temporary, java.nio.file.StandardOpenOption.WRITE)) {
                java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) output.write(buffer);
                output.force(true);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException error) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
