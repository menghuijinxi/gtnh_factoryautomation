package dev.gtnh.portprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.net.ssl.SSLSocket;

import org.junit.Test;

import dev.gtnh.portprobe.core.NetworkSystemTransformer;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.nio.NioEventLoopGroup;

public class ActualNetworkSystemTest {

    private static final String SYSTEM = "net.minecraft.network.NetworkSystem";

    private static final class PatchedLoader extends ClassLoader {

        PatchedLoader() {
            super(ActualNetworkSystemTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.equals(SYSTEM) && !name.startsWith(SYSTEM + "$")
                && !name.equals("net.minecraft.network.PingResponseHandler")) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> result = findLoadedClass(name);
                if (result == null) {
                    try {
                        byte[] bytes = NetworkSystemTransformerTest.classBytes(name);
                        if (name.equals(SYSTEM)) bytes = new NetworkSystemTransformer().transform(name, name, bytes);
                        result = defineClass(name, bytes, 0, bytes.length);
                    } catch (Exception error) {
                        throw new ClassNotFoundException(name, error);
                    }
                }
                if (resolve) resolveClass(result);
                return result;
            }
        }
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field result = type.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    private static String http(int port, String request) throws Exception {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 3000);
            socket.setSoTimeout(3000);
            socket.getOutputStream()
                .write(request.getBytes(StandardCharsets.US_ASCII));
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            InputStream input = socket.getInputStream();
            byte[] buffer = new byte[4096];
            for (int size = input.read(buffer); size != -1; size = input.read(buffer)) response.write(buffer, 0, size);
            return new String(response.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String https(TlsTestSupport tls, int port, String request) throws Exception {
        try (SSLSocket socket = tls.connect(port)) {
            assertEquals(
                "TLSv1.2",
                socket.getSession()
                    .getProtocol());
            socket.getOutputStream()
                .write(request.getBytes(StandardCharsets.US_ASCII));
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            InputStream input = socket.getInputStream();
            byte[] buffer = new byte[4096];
            for (int size = input.read(buffer); size != -1; size = input.read(buffer)) response.write(buffer, 0, size);
            return new String(response.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Test
    public void actualForgeInitializerSharesOneTcpEndpointWithoutHttpNetworkManagers() throws Exception {
        Class<?> type = new PatchedLoader().loadClass(SYSTEM);
        Object system = type.getConstructors()[0].newInstance(new Object[] { null });
        NioEventLoopGroup group = (NioEventLoopGroup) field(type, "eventLoops").get(null);
        try (TlsTestSupport tls = new TlsTestSupport()) {
            ProbeTls.load(tls.keys, TlsTestSupport.PASSWORD);
            type.getMethod("addLanEndpoint", InetAddress.class, int.class)
                .invoke(system, InetAddress.getLoopbackAddress(), 0);
            List<?> endpoints = (List<?>) field(type, "endpoints").get(system);
            assertEquals(1, endpoints.size());
            Channel listener = ((ChannelFuture) endpoints.get(0)).channel();
            int port = ((InetSocketAddress) listener.localAddress()).getPort();
            String response = http(port, "GET /api/v1/status HTTP/1.1\r\nConnection: close\r\nHost: localhost\r\n\r\n");
            assertTrue(response, response.startsWith("HTTP/1.1 200 OK"));
            assertTrue(response, response.contains("\"sharedMinecraftPort\":true"));
            assertTrue(response, response.contains("\"transport\":\"http\""));
            String secure = https(
                tls,
                port,
                "GET /api/v1/status HTTP/1.1\r\nConnection: close\r\nHost: localhost\r\n\r\n");
            assertTrue(secure, secure.startsWith("HTTP/1.1 200 OK"));
            assertTrue(secure, secure.contains("\"transport\":\"https\""));
            assertTrue(secure, secure.contains("\"tlsAvailable\":true"));
            String page = https(tls, port, "GET / HTTP/1.1\r\nConnection: close\r\nHost: localhost\r\n\r\n");
            assertTrue(page, page.contains("同端口 HTTPS 访问成功"));
            String head = https(
                tls,
                port,
                "HEAD /api/v1/status HTTP/1.1\r\nConnection: close\r\nHost: localhost\r\n\r\n");
            assertTrue(head, head.startsWith("HTTP/1.1 200 OK"));
            assertEquals("", head.substring(head.indexOf("\r\n\r\n") + 4));
            // A broken replacement certificate must not discard the previously loaded valid identity.
            try {
                ProbeTls.load(tls.keys, "wrong-password".toCharArray());
                throw new AssertionError("Invalid PKCS12 password was accepted");
            } catch (java.io.IOException expected) {
                assertTrue(ProbeTls.available());
            }
            assertTrue(
                https(tls, port, "GET /api/v1/status HTTP/1.1\r\nConnection: close\r\nHost: localhost\r\n\r\n")
                    .contains("\"transport\":\"https\""));
            List<?> managers = (List<?>) field(type, "networkManagers").get(system);
            assertEquals(0, managers.size());
            try (Socket game = new Socket()) {
                game.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 3000);
                // Incomplete ordinary handshake: splitter waits, while NetworkManager must already be active.
                game.getOutputStream()
                    .write(new byte[] { 71, 0, 5 });
                long deadline = System.nanoTime() + 3_000_000_000L;
                Object manager = null;
                while (System.nanoTime() < deadline) {
                    synchronized (managers) {
                        if (!managers.isEmpty()) manager = managers.get(0);
                    }
                    if (manager != null && (Boolean) manager.getClass()
                        .getMethod("isChannelOpen")
                        .invoke(manager)) break;
                    Thread.sleep(10);
                }
                assertEquals(1, managers.size());
                assertTrue(
                    (Boolean) manager.getClass()
                        .getMethod("isChannelOpen")
                        .invoke(manager));
                Channel child = (Channel) field(manager.getClass(), "channel").get(manager);
                // Wait for the current I/O callback to finish, including channelActive's attribute setup.
                child.eventLoop()
                    .submit(new Runnable() {

                        @Override
                        public void run() {}
                    })
                    .syncUninterruptibly();
                assertEquals(
                    "HANDSHAKING",
                    child.attr(net.minecraft.network.NetworkManager.attrKeyConnectionState)
                        .get()
                        .toString());
                assertTrue(
                    child.pipeline()
                        .get("packet_handler") == manager);
                assertTrue(
                    child.pipeline()
                        .get("splitter") != null);
                assertTrue(
                    child.pipeline()
                        .get("http_probe_detect") == null);
                child.close()
                    .syncUninterruptibly();
            }
            assertEquals(1, endpoints.size());
        } finally {
            ProbeTls.clear();
            type.getMethod("terminateEndpoints")
                .invoke(system);
            group.shutdownGracefully(0, 1, java.util.concurrent.TimeUnit.SECONDS)
                .syncUninterruptibly();
        }
    }
}
