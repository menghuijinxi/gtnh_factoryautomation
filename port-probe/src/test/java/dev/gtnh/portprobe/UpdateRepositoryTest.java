package dev.gtnh.portprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.Assume;
import org.junit.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.portprobe.updates.JarIdentity;
import dev.gtnh.portprobe.updates.UpdateRepository;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;

public class UpdateRepositoryTest {

    @Test
    public void cppAndJavaReadIdenticalIdsFromInstalledGtnhJarsWithoutModifyingInstance() throws Exception {
        Path game = Paths.get("D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft");
        Path executable = Paths.get("build/libs/gtnh-mod-sync-0.1.1.exe")
            .toAbsolutePath();
        Assume.assumeTrue(Files.isDirectory(game.resolve("mods")) && Files.isRegularFile(executable));
        Path output = Files.createTempFile("gtnh-jar-inventory", ".json");
        Process child = new ProcessBuilder(executable.toString(), "--inventory", "--game-dir", game.toString())
            .redirectErrorStream(true)
            .redirectOutput(output.toFile())
            .start();
        assertTrue("Inventory timed out", child.waitFor(90, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(new String(Files.readAllBytes(output), StandardCharsets.UTF_8), 0, child.exitValue());
        int count = 0;
        for (JsonElement file : new JsonParser().parse(new String(Files.readAllBytes(output), StandardCharsets.UTF_8))
            .getAsJsonArray()) {
            JsonObject entry = file.getAsJsonObject();
            Path path = Paths.get(
                entry.get("path")
                    .getAsString());
            java.util.Set<String> cpp = new java.util.TreeSet<>();
            for (JsonElement id : entry.getAsJsonArray("ids")) cpp.add(id.getAsString());
            assertEquals(
                path.toString(),
                JarIdentity.read(path)
                    .keySet(),
                cpp);
            assertEquals(
                path.toString(),
                UpdateRepository.hashFile(path),
                entry.get("sha256")
                    .getAsString());
            count++;
        }
        assertTrue("Expected full GTNH inventory", count > 200);
        System.out.println("Real GTNH JAR identity/hash audit passed: " + count);
        Files.delete(output);
    }

    @Test
    public void prismWrapperPreservesPipesExitCodeAndGameLifetimeLock() throws Exception {
        Path executable = Paths.get("build/libs/gtnh-mod-sync-0.1.1.exe")
            .toAbsolutePath();
        Path fixture = Paths.get("build/updater/Release/sync_tests.exe")
            .toAbsolutePath();
        Assume.assumeTrue(Files.isRegularFile(executable) && Files.isRegularFile(fixture));
        Path game = Files.createTempDirectory("gtnh-wrapper");
        Process child = new ProcessBuilder(
            executable.toString(),
            "--wrap",
            "--game-dir",
            game.toString(),
            "--",
            fixture.toString(),
            "--echo").start();
        try {
            BufferedReader input = new BufferedReader(
                new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8));
            assertEquals("READY", input.readLine());
            boolean locked = false;
            try (java.nio.channels.FileChannel lock = java.nio.channels.FileChannel
                .open(game.resolve(".gtnh-mod-sync/game.running"), java.nio.file.StandardOpenOption.WRITE)) {
                // The Win32 wrapper denies sharing, including Java file opens.
            } catch (java.io.IOException expected) {
                locked = true;
            }
            assertTrue("Game lifetime lock must be held", locked);
            OutputStreamWriter output = new OutputStreamWriter(child.getOutputStream(), StandardCharsets.UTF_8);
            output.write("Prism stdin: spaces and 中文\n");
            output.flush();
            assertEquals("Prism stdin: spaces and 中文", input.readLine());
            assertTrue(child.waitFor(10, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(7, child.exitValue());
            try (java.nio.channels.FileChannel lock = java.nio.channels.FileChannel
                .open(game.resolve(".gtnh-mod-sync/game.running"), java.nio.file.StandardOpenOption.WRITE)) {
                assertTrue(lock.isOpen());
            }
        } finally {
            child.destroyForcibly();
        }
    }

    private static Path jar(Path directory, String name, String id, String version) throws Exception {
        Files.createDirectories(directory);
        Path path = directory.resolve(name);
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(path))) {
            output.putNextEntry(new JarEntry("mcmod.info"));
            output.write(
                ("[{\"modid\":\"" + id + "\",\"version\":\"" + version + "\"}]").getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return path;
    }

    private static JsonObject payload(UpdateRepository repository) {
        JsonObject envelope = new JsonParser().parse(new String(repository.envelope, StandardCharsets.UTF_8))
            .getAsJsonObject();
        return new JsonParser().parse(
            new String(
                Base64.getDecoder()
                    .decode(
                        envelope.get("payload")
                            .getAsString()),
                StandardCharsets.UTF_8))
            .getAsJsonObject();
    }

    private static Map<Path, Map<String, String>> sources(Path... jars) throws Exception {
        Map<Path, Map<String, String>> sources = new HashMap<>();
        for (Path jar : jars) sources.put(jar, JarIdentity.read(jar));
        return sources;
    }

    @Test
    public void automaticSnapshotExcludesServerOnlyAndSignsExactBytes() throws Exception {
        Path game = Files.createTempDirectory("gtnh-update-server");
        Path common = jar(game.resolve("mods"), "demo-2.jar", "demo", "2");
        Path server = jar(game.resolve("mods"), "server.jar", "serveronly", "1");
        Map<Path, Map<String, String>> sources = sources(common, server);
        UpdateRepository first = UpdateRepository
            .create(game, sources, Collections.singleton("serveronly"), Collections.emptyList());
        JsonObject data = payload(first);
        assertEquals(
            1,
            data.getAsJsonArray("files")
                .size());
        assertEquals(
            1,
            data.get("sequence")
                .getAsLong());
        String digest = data.getAsJsonArray("files")
            .get(0)
            .getAsJsonObject()
            .get("sha256")
            .getAsString();
        assertNotNull(first.object(digest));
        assertEquals(UpdateRepository.hashFile(common), digest);
        JsonObject signed = new JsonParser().parse(new String(first.envelope, StandardCharsets.UTF_8))
            .getAsJsonObject();
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(
            KeyFactory.getInstance("RSA")
                .generatePublic(
                    new X509EncodedKeySpec(Files.readAllBytes(game.resolve("singleport-updates/public-key.der")))));
        verifier.update(
            Base64.getDecoder()
                .decode(
                    signed.get("payload")
                        .getAsString()));
        assertTrue(
            verifier.verify(
                Base64.getDecoder()
                    .decode(
                        signed.get("signature")
                            .getAsString())));
        UpdateRepository repeated = UpdateRepository
            .create(game, sources, Collections.singleton("serveronly"), Collections.emptyList());
        assertEquals(
            1,
            payload(repeated).get("sequence")
                .getAsLong());
        assertEquals(first.fingerprint, repeated.fingerprint);
        Files.delete(common);
        Path lower = jar(game.resolve("mods"), "demo-1.jar", "demo", "1");
        UpdateRepository downgraded = UpdateRepository
            .create(game, sources(lower, server), Collections.singleton("serveronly"), Collections.emptyList());
        assertEquals(
            2,
            payload(downgraded).get("sequence")
                .getAsLong());
        assertEquals(
            "1",
            payload(downgraded).getAsJsonArray("files")
                .get(0)
                .getAsJsonObject()
                .getAsJsonObject("mods")
                .get("demo")
                .getAsString());
    }

    @Test
    public void cppUpdaterDownloadsFromRealSharedTcpEndpointAndPreservesExtraMods() throws Exception {
        Path executable = Paths.get("build/libs/gtnh-mod-sync-0.1.1.exe")
            .toAbsolutePath();
        Assume.assumeTrue("Build C++ updater before cross-language integration test", Files.isRegularFile(executable));
        Path root = Files.createTempDirectory("gtnh-cross-language");
        Path server = root.resolve("server");
        Path common = jar(server.resolve("mods"), "demo-2.jar", "demo", "2");
        Path another = jar(server.resolve("mods"), "other-1.jar", "other", "1");
        UpdateRepository repository = UpdateRepository
            .create(server, sources(common, another), Collections.emptySet(), Collections.emptyList());
        UpdateRepository.active = repository;
        Path client = root.resolve("client");
        Path old = jar(client.resolve("mods"), "demo-9.jar", "demo", "9");
        Path extra = jar(client.resolve("mods"), "client-extra.jar", "extra", "7");
        String extraDigest = UpdateRepository.hashFile(extra);
        NioEventLoopGroup group = new NioEventLoopGroup(1);
        Channel listener = null;
        try {
            listener = new ServerBootstrap().group(group)
                .channel(NioServerSocketChannel.class)
                .childHandler(ProbeHooks.wrap(new ChannelInitializer<Channel>() {

                    @Override
                    protected void initChannel(Channel channel) {
                        channel.close();
                    }
                }))
                .bind("127.0.0.1", 0)
                .sync()
                .channel();
            String address = "http://127.0.0.1:" + ((java.net.InetSocketAddress) listener.localAddress()).getPort();
            assertEquals(0, invoke(executable, client, address, "", "--check"));
            assertTrue(Files.exists(old));
            assertFalse(Files.exists(client.resolve("mods/demo-2.jar")));
            assertEquals(0, invoke(executable, client, address, "", "--sync"));
            assertFalse(Files.exists(old));
            assertEquals(0, invoke(executable, client, address, repository.fingerprint, "--check"));
            assertEquals(
                UpdateRepository.hashFile(common),
                UpdateRepository.hashFile(client.resolve("mods/demo-2.jar")));
            assertTrue(Files.exists(client.resolve("mods/other-1.jar")));
            assertEquals(extraDigest, UpdateRepository.hashFile(extra));
            assertEquals(0, invoke(executable, client, address, "", "--sync"));
            byte[] originalEnvelope = repository.envelope.clone();
            int payloadOffset = new String(originalEnvelope, StandardCharsets.US_ASCII).indexOf("\"payload\":\"") + 11;
            assertTrue(payloadOffset > 11);
            repository.envelope[payloadOffset] = repository.envelope[payloadOffset] == 'A' ? (byte) 'B' : (byte) 'A';
            assertEquals(1, invoke(executable, client, address, "", "--sync"));
            System.arraycopy(originalEnvelope, 0, repository.envelope, 0, originalEnvelope.length);
            assertEquals(
                1,
                invoke(executable, client, address, String.join("", Collections.nCopies(64, "0")), "--sync"));
            Files.delete(common);
            Path next = jar(server.resolve("mods"), "demo-12.jar", "demo", "12");
            UpdateRepository.active = UpdateRepository
                .create(server, sources(next, another), Collections.emptySet(), Collections.emptyList());
            UpdateRepository higher = UpdateRepository.active;
            JsonObject higherFile = payload(higher).getAsJsonArray("files")
                .get(0)
                .getAsJsonObject();
            Path object = higher.object(
                higherFile.get("sha256")
                    .getAsString());
            byte[] originalObject = Files.readAllBytes(object);
            byte[] corruptedObject = originalObject.clone();
            corruptedObject[corruptedObject.length / 2] ^= 1;
            Files.write(object, corruptedObject);
            assertEquals(1, invoke(executable, client, address, "", "--sync"));
            assertTrue("Failed download must preserve installed JAR", Files.exists(client.resolve("mods/demo-2.jar")));
            Files.write(object, originalObject);
            assertEquals(0, invoke(executable, client, address, "", "--sync"));
            assertFalse(Files.exists(client.resolve("mods/demo-2.jar")));
            UpdateRepository.active = repository;
            assertEquals(1, invoke(executable, client, address, "", "--sync"));
            assertTrue("Old publication must not roll back client", Files.exists(client.resolve("mods/demo-12.jar")));
            Files.delete(next);
            Path downgrade = jar(server.resolve("mods"), "demo-1.jar", "demo", "1");
            UpdateRepository.active = UpdateRepository
                .create(server, sources(downgrade, another), Collections.emptySet(), Collections.emptyList());
            assertEquals(0, invoke(executable, client, address, "", "--sync"));
            assertFalse(Files.exists(client.resolve("mods/demo-12.jar")));
            assertTrue(Files.exists(client.resolve("mods/demo-1.jar")));
            UpdateRepository.active = UpdateRepository
                .create(server, sources(another), Collections.emptySet(), Collections.emptyList());
            assertEquals(0, invoke(executable, client, address, "", "--sync"));
            assertTrue(
                "Server list removal must preserve local extra",
                Files.exists(client.resolve("mods/demo-1.jar")));
            assertEquals(extraDigest, UpdateRepository.hashFile(extra));
            // Reinstalling the service can produce a new signing key and sequence. Default
            // address-based sync must continue without a manual fingerprint rebind.
            Path resetServer = root.resolve("reset-server");
            Path resetCommon = jar(resetServer.resolve("mods"), "other-1.jar", "other", "1");
            UpdateRepository reset = UpdateRepository
                .create(resetServer, sources(resetCommon), Collections.emptySet(), Collections.emptyList());
            assertFalse(repository.fingerprint.equals(reset.fingerprint));
            UpdateRepository.active = reset;
            assertEquals(1, invoke(executable, client, address, repository.fingerprint, "--sync"));
            assertEquals(0, invoke(executable, client, address, "", "--sync"));
            assertEquals(0, invoke(executable, client, address, "", "--sync"));
            assertTrue(Files.exists(client.resolve("mods/demo-1.jar")));
            assertEquals(extraDigest, UpdateRepository.hashFile(extra));
        } finally {
            UpdateRepository.active = null;
            if (listener != null) listener.close()
                .sync();
            group.shutdownGracefully(0, 5, java.util.concurrent.TimeUnit.SECONDS)
                .sync();
        }
    }

    private static int invoke(Path executable, Path client, String server, String fingerprint, String mode)
        throws Exception {
        java.util.List<String> arguments = new java.util.ArrayList<>(
            Arrays.asList(executable.toString(), mode, "--game-dir", client.toString(), "--server", server));
        if (!fingerprint.isEmpty()) {
            arguments.add("--fingerprint");
            arguments.add(fingerprint);
        }
        Process child = new ProcessBuilder(arguments).redirectErrorStream(true)
            .start();
        assertTrue("C++ updater timed out", child.waitFor(30, java.util.concurrent.TimeUnit.SECONDS));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = child.getInputStream()
            .read(buffer)) != -1) output.write(buffer, 0, count);
        System.out.println(new String(output.toByteArray(), StandardCharsets.UTF_8));
        return child.exitValue();
    }
}
