package dev.gtnh.portprobe.updates;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.portprobe.ProbeSettings;

/** A completed, signed snapshot of the files selected at server startup. */
public final class UpdateRepository {

    public static volatile UpdateRepository active;
    public static volatile String error = "server_not_ready";
    public static final ThreadPoolExecutor IO = new ThreadPoolExecutor(
        2,
        2,
        30,
        TimeUnit.SECONDS,
        new ArrayBlockingQueue<Runnable>(8),
        runnable -> {
            Thread thread = new Thread(runnable, "SinglePortUpdateIO");
            thread.setDaemon(true);
            return thread;
        });
    private static final Gson JSON = new Gson();
    public final byte[] envelope;
    public final byte[] publicKey;
    public final String fingerprint;
    private final Map<String, Path> objects;

    private UpdateRepository(byte[] envelope, byte[] publicKey, String fingerprint, Map<String, Path> objects) {
        this.envelope = envelope;
        this.publicKey = publicKey;
        this.fingerprint = fingerprint;
        this.objects = Collections.unmodifiableMap(objects);
    }

    public Path object(String hash) {
        return objects.get(hash);
    }

    public static UpdateRepository create(Path game, Map<Path, Map<String, String>> sources, Set<String> excludedIds,
        List<String> excludedPrefixes) throws Exception {
        Path storage = game.resolve("singleport-updates");
        Path objectsDir = storage.resolve("objects");
        Files.createDirectories(objectsDir);
        KeyPair pair = keys(storage);
        RSAPublicKey rsa = (RSAPublicKey) pair.getPublic();
        String modulus = rsa.getModulus()
            .toString(16);
        if ((modulus.length() & 1) != 0) modulus = "0" + modulus;
        long exponent = rsa.getPublicExponent()
            .longValueExact();
        String fingerprint = hash((modulus + ":" + exponent).getBytes(StandardCharsets.US_ASCII));
        JsonObject key = new JsonObject();
        key.addProperty("algorithm", "RSA-SHA256");
        key.addProperty("modulus", modulus);
        key.addProperty("exponent", exponent);
        key.addProperty("fingerprint", fingerprint);

        List<Path> paths = new ArrayList<>(sources.keySet());
        Collections.sort(paths);
        JsonArray files = new JsonArray();
        Map<String, Path> objects = new HashMap<>();
        Set<String> allIds = new TreeSet<>();
        Set<String> destinations = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Path realGame = game.toRealPath();
        for (Path source : paths) {
            if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) continue;
            Path real = source.toRealPath();
            if (!real.startsWith(realGame.resolve("mods"))) throw new IOException("Mod source outside mods: " + source);
            String name = source.getFileName()
                .toString();
            if (!name.toLowerCase(Locale.ROOT)
                .endsWith(".jar")) continue;
            Map<String, String> loadedIds = sources.get(source);
            Map<String, String> ids = JarIdentity.read(real);
            // File identities must match the static parser in the updater. FML's active list may
            // omit metadata entries or include synthetic containers, so use it only for versions.
            for (Map.Entry<String, String> loaded : loadedIds.entrySet())
                if (ids.containsKey(loaded.getKey())) ids.put(loaded.getKey(), loaded.getValue());
            boolean excluded = loadedIds.keySet()
                .stream()
                .anyMatch(excludedIds::contains);
            excluded |= ids.keySet()
                .stream()
                .anyMatch(excludedIds::contains);
            for (String prefix : excludedPrefixes) if (name.toLowerCase(Locale.ROOT)
                .startsWith(prefix.toLowerCase(Locale.ROOT))) excluded = true;
            if (excluded) {
                ProbeSettings.LOG.info("Update sync excludes {} ({})", name, ids.keySet());
                continue;
            }
            if (ids.isEmpty()) throw new IOException("Cannot determine identity for mod: " + name);
            for (String id : ids.keySet())
                if (!allIds.add(id)) throw new IOException("Duplicate published mod identity: " + id);
            if (!destinations.add(name)) throw new IOException("Duplicate published filename: " + name);
            long sizeBefore = Files.size(real);
            if (sizeBefore > 512L * 1024 * 1024) throw new IOException("Mod exceeds 512 MiB: " + name);
            long modified = Files.getLastModifiedTime(real)
                .toMillis();
            Path temporary = Files.createTempFile(objectsDir, "snapshot-", ".tmp");
            String digest;
            try {
                Files.copy(real, temporary, StandardCopyOption.REPLACE_EXISTING);
                digest = hashFile(temporary);
                if (sizeBefore != Files.size(real) || modified != Files.getLastModifiedTime(real)
                    .toMillis() || !digest.equals(hashFile(real)))
                    throw new IOException("Mod changed during snapshot: " + name);
                Path object = objectsDir.resolve(digest);
                if (Files.exists(object) && digest.equals(hashFile(object))) Files.delete(temporary);
                else Files.move(temporary, object, StandardCopyOption.REPLACE_EXISTING);
                objects.put(digest, object);
            } finally {
                Files.deleteIfExists(temporary);
            }
            JsonObject file = new JsonObject();
            file.addProperty("path", "mods/" + name);
            file.addProperty("size", sizeBefore);
            file.addProperty("sha256", digest);
            file.add("mods", JSON.toJsonTree(ids));
            files.add(file);
        }
        if (files.size() == 0) throw new IOException("No common mods selected; refusing empty snapshot");
        JsonObject payload = new JsonObject();
        payload.addProperty("schema", 1);
        payload.addProperty("minecraft", "1.7.10");
        payload.addProperty("baseline", "GTNH-2.9.0-RC-1");
        payload.addProperty("publisher", fingerprint);
        payload.add("files", files);
        String contentHash = hash(
            JSON.toJson(payload)
                .getBytes(StandardCharsets.UTF_8));
        Path previous = storage.resolve("publication.json");
        long sequence = 1;
        if (Files.exists(previous)) {
            JsonObject state = new JsonParser().parse(new String(Files.readAllBytes(previous), StandardCharsets.UTF_8))
                .getAsJsonObject();
            sequence = state.get("sequence")
                .getAsLong();
            if (!contentHash.equals(
                state.get("contentHash")
                    .getAsString()))
                sequence = Math.addExact(sequence, 1);
        }
        payload.addProperty("sequence", sequence);
        byte[] data = JSON.toJson(payload)
            .getBytes(StandardCharsets.UTF_8);
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate());
        signer.update(data);
        JsonObject signed = new JsonObject();
        signed.add("key", key);
        signed.addProperty(
            "payload",
            Base64.getEncoder()
                .encodeToString(data));
        signed.addProperty(
            "signature",
            Base64.getEncoder()
                .encodeToString(signer.sign()));
        JsonObject state = new JsonObject();
        state.addProperty("sequence", sequence);
        state.addProperty("contentHash", contentHash);
        atomicWrite(
            previous,
            JSON.toJson(state)
                .getBytes(StandardCharsets.UTF_8));
        atomicWrite(
            storage.resolve("public-key.json"),
            JSON.toJson(key)
                .getBytes(StandardCharsets.UTF_8));
        byte[] envelope = JSON.toJson(signed)
            .getBytes(StandardCharsets.UTF_8);
        atomicWrite(storage.resolve("manifest.json"), envelope);
        return new UpdateRepository(
            envelope,
            JSON.toJson(key)
                .getBytes(StandardCharsets.UTF_8),
            fingerprint,
            objects);
    }

    private static KeyPair keys(Path storage) throws Exception {
        Path privateFile = storage.resolve("private-key.der");
        Path publicFile = storage.resolve("public-key.der");
        if (Files.exists(privateFile) || Files.exists(publicFile)) {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            return new KeyPair(
                factory.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(publicFile))),
                factory.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(privateFile))));
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        atomicWrite(
            privateFile,
            pair.getPrivate()
                .getEncoded());
        atomicWrite(
            publicFile,
            pair.getPublic()
                .getEncoded());
        return pair;
    }

    public static void atomicWrite(Path destination, byte[] bytes) throws IOException {
        Path temporary = Files.createTempFile(destination.getParent(), "update-", ".tmp");
        try {
            Files.write(temporary, bytes);
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static String hash(byte[] data) throws Exception {
        return hex(
            MessageDigest.getInstance("SHA-256")
                .digest(data));
    }

    public static String hashFile(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[65536];
        try (java.io.InputStream input = Files.newInputStream(file)) {
            int count;
            while ((count = input.read(buffer)) >= 0) digest.update(buffer, 0, count);
        }
        return hex(digest.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder output = new StringBuilder();
        for (byte value : bytes) output.append(String.format(Locale.ROOT, "%02x", value & 255));
        return output.toString();
    }
}
