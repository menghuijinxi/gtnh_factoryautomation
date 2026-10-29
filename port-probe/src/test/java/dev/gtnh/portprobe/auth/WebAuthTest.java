package dev.gtnh.portprobe.auth;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.portprobe.ProbeHooks;
import dev.gtnh.portprobe.ProbeTls;
import dev.gtnh.portprobe.TlsTestSupport;
import dev.gtnh.webaccount.AccountCrypto;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;

public class WebAuthTest {

    private static final String HOST = "localhost:21134";
    private static final String ORIGIN = "https://" + HOST;

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    private static String request(TlsTestSupport tls, int port, String method, String path, String headers, String body)
        throws Exception {
        return request(tls, port, method, path, HOST, headers, body);
    }

    private static String request(TlsTestSupport tls, int port, String method, String path, String host, String headers,
        String body) throws Exception {
        try (Socket socket = tls == null ? new Socket() : tls.connect(port)) {
            if (tls == null) socket.connect(new InetSocketAddress("127.0.0.1", port), 3000);
            socket.setSoTimeout(5000);
            String request = method + " "
                + path
                + " HTTP/1.1\r\nConnection: close\r\nHost: "
                + host
                + "\r\nContent-Length: "
                + body.getBytes(StandardCharsets.UTF_8).length
                + "\r\n"
                + headers
                + "\r\n"
                + body;
            socket.getOutputStream()
                .write(request.getBytes(StandardCharsets.UTF_8));
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            InputStream input = socket.getInputStream();
            byte[] buffer = new byte[4096];
            for (int read; (read = input.read(buffer)) != -1;) bytes.write(buffer, 0, read);
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static int binaryIndex(byte[] value, int start) {
        for (int i = start; i < value.length - 1; i++) if (value[i] == 13 && value[i + 1] == 10) return i;
        throw new AssertionError("Incomplete chunk");
    }

    private static byte[] raw(TlsTestSupport tls, int port, String request) throws Exception {
        try (Socket socket = tls.connect(port)) {
            socket.setSoTimeout(5000);
            socket.getOutputStream()
                .write(request.getBytes(StandardCharsets.UTF_8));
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            byte[] block = new byte[4096];
            for (int n; (n = socket.getInputStream()
                .read(block)) != -1;) result.write(block, 0, n);
            return result.toByteArray();
        }
    }

    private static String header(String response, String name) {
        for (String line : response.split("\r\n")) if (line.toLowerCase(java.util.Locale.ROOT)
            .startsWith(name.toLowerCase(java.util.Locale.ROOT) + ": ")) return line.substring(name.length() + 2);
        throw new AssertionError("Missing header: " + name);
    }

    private static JsonObject json(String response) {
        return new JsonParser().parse(response.split("\r\n\r\n", 2)[1])
            .getAsJsonObject();
    }

    private static String cookieHeader(String response, String name) {
        for (String line : response.split("\r\n"))
            if (line.startsWith("Set-Cookie: " + name + "=")) return line.substring("Set-Cookie: ".length());
        throw new AssertionError("Missing cookie: " + name);
    }

    @Test
    public void actualHttpsRememberedLoginResumesAfterRestartRenewsAndRevokesOnLogout() throws Exception {
        Path world = temporary.newFolder()
            .toPath();
        AtomicLong clock = new AtomicLong(1000);
        AuthService service = new AuthService(AuthServiceTest.OPTIONS, new AccountStore(world), clock::get);
        AuthServiceTest.register(service, AuthServiceTest.PLAYER, "player");
        NioEventLoopGroup group = new NioEventLoopGroup(1);
        Channel listener = null;
        WebAuth auth = new WebAuth(service);
        try (TlsTestSupport tls = new TlsTestSupport()) {
            ProbeTls.load(tls.keys, TlsTestSupport.PASSWORD);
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
            int port = ((InetSocketAddress) listener.localAddress()).getPort();
            String common = "Content-Type: application/json\r\nOrigin: " + ORIGIN + "\r\n";
            AuthService.Attempt attempt = service.begin("player", AccountCrypto.random(), "127.0.0.1", "");
            JsonObject finish = new JsonObject();
            finish.addProperty("attempt", attempt.id);
            finish.addProperty("proof", AuthServiceTest.proof(service, attempt, AuthServiceTest.PASSWORD));
            finish.addProperty("remember", true);
            String finished = request(
                tls,
                port,
                "POST",
                "/api/v1/auth/finish",
                common + "Cookie: " + AuthService.PENDING_COOKIE + "=" + attempt.browser + "\r\n",
                finish.toString());
            assertTrue(finished, finished.startsWith("HTTP/1.1 200"));
            String remembered = cookieHeader(finished, AuthService.REMEMBER_COOKIE);
            assertTrue(remembered.contains("Max-Age=604800; Secure; HttpOnly; SameSite=Strict"));
            assertTrue(remembered.contains("Path=/"));
            assertFalse(remembered.contains("Domain="));
            assertFalse(json(finished).has("rememberCode"));
            String rememberedCookie = remembered.split(";", 2)[0];
            String previousSession = cookieHeader(finished, AuthService.SESSION_COOKIE).split(";", 2)[0];
            auth.close();
            clock.addAndGet(6 * AuthService.SESSION_TTL);
            service = new AuthService(AuthServiceTest.OPTIONS, new AccountStore(world), clock::get);
            auth = new WebAuth(service);
            String cookies = "Cookie: " + rememberedCookie + "; " + previousSession + "\r\n";
            JsonObject me = json(request(tls, port, "GET", "/api/v1/auth/me", cookies, ""));
            assertFalse(
                me.get("authenticated")
                    .getAsBoolean());
            assertTrue(
                me.get("remembered")
                    .getAsBoolean());
            long expires = service.store.remembered.values()
                .iterator()
                .next().expires;
            assertTrue(request(tls, port, "GET", "/api/v1/auth/resume", cookies, "").startsWith("HTTP/1.1 405"));
            assertTrue(
                request(
                    tls,
                    port,
                    "POST",
                    "/api/v1/auth/resume",
                    "Content-Type: application/json\r\nOrigin: https://other.example\r\n" + cookies,
                    "{}").startsWith("HTTP/1.1 403"));
            assertEquals(
                expires,
                service.store.remembered.values()
                    .iterator()
                    .next().expires);
            String resumed = request(tls, port, "POST", "/api/v1/auth/resume", common + cookies, "{}");
            assertTrue(resumed, resumed.startsWith("HTTP/1.1 200"));
            assertTrue(
                json(resumed).get("authenticated")
                    .getAsBoolean());
            assertTrue(cookieHeader(resumed, AuthService.REMEMBER_COOKIE).contains("Max-Age=604800"));
            String newSession = cookieHeader(resumed, AuthService.SESSION_COOKIE).split(";", 2)[0];
            assertNotEquals(previousSession, newSession);
            assertEquals(
                clock.get() + AuthService.REMEMBER_TTL,
                service.store.remembered.values()
                    .iterator()
                    .next().expires);
            String logout = request(
                tls,
                port,
                "POST",
                "/api/v1/auth/logout",
                common + "Cookie: " + rememberedCookie + "; " + newSession + "\r\n",
                "{\"csrf\":\"" + json(resumed).get("csrf")
                    .getAsString() + "\"}");
            assertTrue(logout, logout.startsWith("HTTP/1.1 200"));
            assertTrue(cookieHeader(logout, AuthService.REMEMBER_COOKIE).contains("Max-Age=0"));
            auth.close();
            auth = new WebAuth(new AuthService(AuthServiceTest.OPTIONS, new AccountStore(world), clock::get));
            String invalid = request(tls, port, "POST", "/api/v1/auth/resume", common + cookies, "{}");
            assertFalse(
                json(invalid).get("authenticated")
                    .getAsBoolean());
            assertTrue(cookieHeader(invalid, AuthService.REMEMBER_COOKIE).contains("Max-Age=0"));
        } finally {
            auth.close();
            ProbeTls.clear();
            if (listener != null) listener.close()
                .syncUninterruptibly();
            group.shutdownGracefully()
                .syncUninterruptibly();
        }
    }

    @Test
    public void actualSamePortHttpsLoginProofSessionAndCsrfLogout() throws Exception {
        AuthService service = new AuthService(
            AuthServiceTest.OPTIONS,
            new AccountStore(
                temporary.newFolder()
                    .toPath()),
            System::currentTimeMillis);
        AuthServiceTest.register(service, AuthServiceTest.PLAYER, "player");
        NioEventLoopGroup group = new NioEventLoopGroup(1);
        Channel listener = null;
        try (TlsTestSupport tls = new TlsTestSupport(); WebAuth auth = new WebAuth(service)) {
            ProbeTls.load(tls.keys, TlsTestSupport.PASSWORD);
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
            int port = ((InetSocketAddress) listener.localAddress()).getPort();
            assertTrue(request(null, port, "GET", "/api/v1/status", "", "").contains("\"transport\":\"http\""));
            assertTrue(request(null, port, "POST", "/api/v1/auth/start", "", "{}").startsWith("HTTP/1.1 426"));
            for (String method : new String[] { "GET", "HEAD" }) {
                String redirected = request(null, port, method, "/", "", "");
                assertTrue(redirected.startsWith("HTTP/1.1 307"));
                assertEquals(ORIGIN + "/", header(redirected, "Location"));
                assertEquals("0", header(redirected, "Content-Length"));
                assertEquals("", redirected.split("\r\n\r\n", 2)[1]);
            }
            String ipv6Redirect = request(null, port, "GET", "/", "[::1]:21134", "", "");
            assertEquals("https://[::1]:21134/", header(ipv6Redirect, "Location"));
            assertTrue(request(null, port, "GET", "/", "Host: second.example\r\n", "").startsWith("HTTP/1.1 400"));
            assertTrue(request(null, port, "GET", "/", "user@localhost", "", "").startsWith("HTTP/1.1 400"));
            String page = request(tls, port, "GET", "/", "", "");
            assertTrue(page.contains("/webaccount/login.js"));
            assertTrue(page.contains("背包左侧"));
            assertTrue(page.contains("无需输入旧密码"));
            assertEquals("public, max-age=0, must-revalidate", header(page, "Cache-Control"));
            String cached = request(tls, port, "GET", "/", "If-None-Match: " + header(page, "ETag") + "\r\n", "");
            assertTrue(cached.startsWith("HTTP/1.1 304"));
            assertEquals("", cached.split("\r\n\r\n", 2)[1]);
            byte[] zipped = raw(
                tls,
                port,
                "GET /webaccount/app.js HTTP/1.1\r\nHost: " + HOST
                    + "\r\nAccept-Encoding: gzip\r\nConnection: close\r\n\r\n");
            String binary = new String(zipped, StandardCharsets.ISO_8859_1);
            String[] parts = binary.split("\r\n\r\n", 2);
            assertTrue(parts[0].contains("Content-Encoding: gzip"));
            byte[] compressed = parts[1].getBytes(StandardCharsets.ISO_8859_1);
            if (parts[0].contains("Transfer-Encoding: chunked")) {
                ByteArrayOutputStream decoded = new ByteArrayOutputStream();
                int at = 0;
                while (true) {
                    int line = binaryIndex(compressed, at);
                    int count = Integer.parseInt(new String(compressed, at, line - at, StandardCharsets.US_ASCII), 16);
                    at = line + 2;
                    if (count == 0) break;
                    decoded.write(compressed, at, count);
                    at += count + 2;
                }
                compressed = decoded.toByteArray();
            }
            ByteArrayOutputStream plain = new ByteArrayOutputStream();
            try (InputStream unzip = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(compressed))) {
                byte[] block = new byte[4096];
                for (int n; (n = unzip.read(block)) != -1;) plain.write(block, 0, n);
            }
            assertTrue(new String(plain.toByteArray(), StandardCharsets.UTF_8).contains("webInventory"));
            assertTrue(compressed.length < plain.size() / 2);
            // The second response is ready immediately; the first one goes through account IO.
            String ordered = new String(
                raw(
                    tls,
                    port,
                    "POST /api/v1/auth/start HTTP/1.1\r\nHost: " + HOST
                        + "\r\nOrigin: "
                        + ORIGIN
                        + "\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}"
                        + "GET /webaccount/absent.js HTTP/1.1\r\nHost: "
                        + HOST
                        + "\r\nConnection: close\r\n\r\n"),
                StandardCharsets.UTF_8);
            assertTrue(ordered, ordered.startsWith("HTTP/1.1 403"));
            assertTrue(ordered, ordered.indexOf("HTTP/1.1 404") > ordered.indexOf("invalid_request"));
            assertTrue(header(page, "Content-Security-Policy").contains("script-src 'self'"));
            assertTrue(request(tls, port, "GET", "/webaccount/crypto-worker.js", "", "").contains("sjcl.misc.pbkdf2"));
            assertTrue(request(tls, port, "GET", "/webaccount/sjcl.js", "", "").startsWith("HTTP/1.1 200"));
            String illustration = request(tls, port, "GET", "/webaccount/login-network.png", "", "");
            assertTrue(illustration.startsWith("HTTP/1.1 200"));
            assertEquals("image/png", header(illustration, "Content-Type"));
            assertEquals("public, max-age=0, must-revalidate", header(illustration, "Cache-Control"));
            assertTrue(request(tls, port, "GET", "/webaccount/morphdom.js", "", "").contains("morphdom"));
            assertTrue(page.contains("/webaccount/numbers.js"));
            assertTrue(request(tls, port, "GET", "/webaccount/numbers.js", "", "").contains("window.webNumbers"));
            assertTrue(page.contains("/webaccount/transfers.js"));
            assertTrue(page.contains("/webaccount/transfers.css"));
            assertTrue(page.contains("/webaccount/catalog-groups.js"));
            assertTrue(page.contains("/webaccount/pagination.js"));
            assertTrue(request(tls, port, "GET", "/webaccount/pagination.js", "", "").contains("window.webPagination"));
            for (String asset : new String[] { "recipe-planner-core.js", "recipe-planner.js", "recipe-planner.css" }) {
                assertTrue(page.contains("/webaccount/" + asset));
                String response = request(tls, port, "GET", "/webaccount/" + asset, "", "");
                assertTrue(response.startsWith("HTTP/1.1 200"));
                assertEquals("public, max-age=0, must-revalidate", header(response, "Cache-Control"));
            }
            assertTrue(page.contains("/webaccount/catalog-groups.css"));
            assertTrue(
                request(tls, port, "GET", "/webaccount/catalog-groups.js", "", "").contains("window.webCatalogGroups"));
            assertTrue(request(tls, port, "GET", "/webaccount/catalog-groups.css", "", "").startsWith("HTTP/1.1 200"));
            String transfers = request(tls, port, "GET", "/webaccount/transfers.js", "", "");
            assertTrue(transfers.startsWith("HTTP/1.1 200"));
            assertTrue(transfers.contains("window.webTransfers"));
            assertEquals("public, max-age=0, must-revalidate", header(transfers, "Cache-Control"));
            String transferStyle = request(tls, port, "GET", "/webaccount/transfers.css", "", "");
            assertTrue(transferStyle.startsWith("HTTP/1.1 200"));
            assertTrue(transferStyle.contains(".transfer-workspace"));
            assertEquals("public, max-age=0, must-revalidate", header(transferStyle, "Cache-Control"));
            assertTrue(
                illustration.split("\r\n\r\n", 2)[1].substring(0, 8)
                    .contains("PNG"));
            String illustrationHead = request(tls, port, "HEAD", "/webaccount/login-network.png", "", "");
            assertEquals(header(illustration, "Content-Length"), header(illustrationHead, "Content-Length"));
            assertEquals("", illustrationHead.split("\r\n\r\n", 2)[1]);
            String head = request(tls, port, "HEAD", "/", "", "");
            assertEquals("", head.split("\r\n\r\n", 2)[1]);
            assertEquals(header(page, "Content-Length"), header(head, "Content-Length"));
            assertFalse(
                json(request(tls, port, "GET", "/api/v1/auth/me", "", "")).get("authenticated")
                    .getAsBoolean());
            assertTrue(request(tls, port, "POST", "/api/v1/auth/register", "", "{}").startsWith("HTTP/1.1 404"));
            assertTrue(request(tls, port, "POST", "/api/v1/auth/reset", "", "{}").startsWith("HTTP/1.1 404"));
            assertTrue(
                request(tls, port, "POST", "/api/v1/auth/start", "Content-Type: application/json\r\n", "{}")
                    .startsWith("HTTP/1.1 403"));
            String common = "Content-Type: application/json\r\nOrigin: " + ORIGIN + "\r\n";
            for (String wrongOrigin : new String[] { "https://other.example:21134", "https://localhost:21135",
                "http://localhost:21134", "null" }) {
                assertTrue(
                    request(
                        tls,
                        port,
                        "POST",
                        "/api/v1/auth/start",
                        "Content-Type: application/json\r\nOrigin: " + wrongOrigin + "\r\n",
                        "{}").startsWith("HTTP/1.1 403"));
            }
            assertTrue(request(tls, port, "GET", "/", "Host: second.example\r\n", "").startsWith("HTTP/1.1 400"));
            assertTrue(
                request(tls, port, "POST", "/api/v1/auth/start", common + "Origin: " + ORIGIN + "\r\n", "{}")
                    .startsWith("HTTP/1.1 403"));
            for (String invalidHost : new String[] { "", "localhost:0", "localhost:65536", "user@localhost",
                "localhost/" }) {
                assertTrue(request(tls, port, "GET", "/", invalidHost, "", "").startsWith("HTTP/1.1 400"));
            }
            JsonObject start = new JsonObject();
            start.addProperty("username", "player");
            start.addProperty("nonce", AccountCrypto.random());
            String challengeResponse = request(tls, port, "POST", "/api/v1/auth/start", common, start.toString());
            assertTrue(challengeResponse, challengeResponse.startsWith("HTTP/1.1 200"));
            JsonObject challenge = json(challengeResponse);
            String pendingCookie = header(challengeResponse, "Set-Cookie").split(";", 2)[0];
            assertTrue(header(challengeResponse, "Set-Cookie").contains("Secure; HttpOnly; SameSite=Strict"));
            String serverFirst = challenge.get("serverFirst")
                .getAsString();
            AccountCrypto.Keys keys = AccountCrypto.keys(
                AuthServiceTest.PASSWORD.toCharArray(),
                challenge.get("worldSalt")
                    .getAsString(),
                serverFirst.split(",")[1].substring(2),
                AccountCrypto.ACCOUNT_ITERATIONS);
            JsonObject finish = new JsonObject();
            finish.addProperty(
                "attempt",
                challenge.get("attempt")
                    .getAsString());
            finish.addProperty(
                "proof",
                AccountCrypto.proof(
                    keys,
                    challenge.get("first")
                        .getAsString(),
                    serverFirst));
            String finished = request(
                tls,
                port,
                "POST",
                "/api/v1/auth/finish",
                common + "Cookie: " + pendingCookie + "\r\n",
                finish.toString());
            assertTrue(finished, finished.startsWith("HTTP/1.1 200"));
            assertEquals(
                AccountCrypto.serverProof(
                    keys.serverKey,
                    challenge.get("first")
                        .getAsString(),
                    serverFirst),
                json(finished).get("serverProof")
                    .getAsString());
            keys.clear();
            String sessionCookie = header(finished, "Set-Cookie").split(";", 2)[0];
            assertTrue(
                request(
                    tls,
                    port,
                    "POST",
                    "/api/v1/auth/finish",
                    common + "Cookie: " + pendingCookie + "\r\n",
                    finish.toString()).startsWith("HTTP/1.1 403"));
            JsonObject me = json(request(tls, port, "GET", "/api/v1/auth/me", "Cookie: " + sessionCookie + "\r\n", ""));
            assertEquals(
                AuthServiceTest.PLAYER,
                UUID.fromString(
                    me.get("uuid")
                        .getAsString()));
            assertFalse(me.has("token"));
            assertFalse(me.has("storedKey"));
            assertTrue(
                request(tls, port, "POST", "/api/v1/auth/reset", common + "Cookie: " + sessionCookie + "\r\n", "{}")
                    .startsWith("HTTP/1.1 404"));
            assertTrue(
                request(
                    tls,
                    port,
                    "POST",
                    "/api/v1/auth/logout",
                    common + "Cookie: " + sessionCookie + "\r\n",
                    "{\"csrf\":\"wrong\"}").startsWith("HTTP/1.1 403"));
            String logout = request(
                tls,
                port,
                "POST",
                "/api/v1/auth/logout",
                common + "Cookie: " + sessionCookie + "\r\n",
                "{\"csrf\":\"" + me.get("csrf")
                    .getAsString() + "\"}");
            assertTrue(logout.startsWith("HTTP/1.1 200"));
            assertFalse(
                json(request(tls, port, "GET", "/api/v1/auth/me", "Cookie: " + sessionCookie + "\r\n", ""))
                    .get("authenticated")
                    .getAsBoolean());
            // The same game server supports its domain and IP without a configured/pinned public origin.
            String alternateHost = "127.0.0.1:" + port;
            assertTrue(request(tls, port, "GET", "/", alternateHost, "", "").startsWith("HTTP/1.1 200"));
            String alternateHeaders = "Content-Type: application/json\r\nOrigin: https://" + alternateHost + "\r\n";
            start.addProperty("nonce", AccountCrypto.random());
            String alternateStart = request(
                tls,
                port,
                "POST",
                "/api/v1/auth/start",
                alternateHost,
                alternateHeaders,
                start.toString());
            assertTrue(alternateStart, alternateStart.startsWith("HTTP/1.1 200"));
            JsonObject alternateChallenge = json(alternateStart);
            String alternateServerFirst = alternateChallenge.get("serverFirst")
                .getAsString();
            AccountCrypto.Keys alternateKeys = AccountCrypto.keys(
                AuthServiceTest.PASSWORD.toCharArray(),
                alternateChallenge.get("worldSalt")
                    .getAsString(),
                alternateServerFirst.split(",")[1].substring(2),
                AccountCrypto.ACCOUNT_ITERATIONS);
            JsonObject alternateFinish = new JsonObject();
            alternateFinish.addProperty(
                "attempt",
                alternateChallenge.get("attempt")
                    .getAsString());
            alternateFinish.addProperty(
                "proof",
                AccountCrypto.proof(
                    alternateKeys,
                    alternateChallenge.get("first")
                        .getAsString(),
                    alternateServerFirst));
            alternateKeys.clear();
            String alternateCookie = header(alternateStart, "Set-Cookie").split(";", 2)[0];
            String alternateLogin = request(
                tls,
                port,
                "POST",
                "/api/v1/auth/finish",
                alternateHost,
                alternateHeaders + "Cookie: " + alternateCookie + "\r\n",
                alternateFinish.toString());
            assertTrue(alternateLogin, alternateLogin.startsWith("HTTP/1.1 200"));
            String alternateSession = header(alternateLogin, "Set-Cookie").split(";", 2)[0];
            assertTrue(
                json(
                    request(
                        tls,
                        port,
                        "GET",
                        "/api/v1/auth/me",
                        alternateHost,
                        "Cookie: " + alternateSession + "\r\n",
                        "")).get("authenticated")
                            .getAsBoolean());
        } finally {
            if (listener != null) listener.close()
                .sync();
            group.shutdownGracefully(0, 2, java.util.concurrent.TimeUnit.SECONDS)
                .sync();
            ProbeTls.clear();
        }
    }
}
