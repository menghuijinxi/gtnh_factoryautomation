package dev.gtnh.portprobe.auth;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import net.minecraftforge.common.config.Configuration;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.portprobe.ProbeHttpHandler;
import dev.gtnh.portprobe.ProbeSettings;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebPlatform;
import dev.gtnh.portprobe.api.web.WebUser;
import dev.gtnh.webaccount.PresentationData;
import dev.gtnh.webaccount.WebAddress;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.ssl.SslHandler;

/** Local accounts and sessions in the server-only mod. No external identity services. */
public final class WebAuth implements AutoCloseable {

    private static volatile WebAuth active;
    private final AuthService service;
    private final ThreadPoolExecutor workers;
    private final Set<UUID> gamePending = new HashSet<>();
    private final java.util.Map<String, byte[]> assets = new java.util.HashMap<>();
    private final java.util.Map<String, String> assetTags = new java.util.HashMap<>();

    public static WebAuth configure(Path game, Path world) throws Exception {
        Configuration config = new Configuration(
            game.resolve("config/singleporthttpprobe-auth.cfg")
                .toFile());
        config.load();
        boolean enabled = config
            .getBoolean("enabled", "accounts", true, "Enable game-bound local web accounts. Restart required.");
        String publicUrl = config.getString(
            "publicUrl",
            "accounts",
            "",
            "Optional HTTPS URL override for game-side Open Website. Empty uses the current game connection."
                + " Legacy origin is ignored; web login checks the actual request Host and Origin.");
        if (config.hasChanged()) config.save();
        if (!enabled) return null;
        WebAuth result = new WebAuth(
            new AuthService(new AuthService.Options(publicUrl), new AccountStore(world), System::currentTimeMillis));
        ProbeSettings.LOG.info(
            "Game-bound web accounts enabled; webpage address={}, account data belongs to the current save",
            result.service.options.publicUrl.isEmpty() ? "automatic (current connection)"
                : result.service.options.publicUrl);
        return result;
    }

    WebAuth(AuthService service) throws Exception {
        this.service = service;
        for (String name : new String[] { "index.html", "login.js", "crypto-worker.js", "sjcl.js", "app.js",
            "presentations.js", "style.css", "login-network.png", "morphdom.js", "d3.js", "dagre.js", "numbers.js",
            "chain-graph.js", "transfers.js", "transfers.css", "catalog-groups.js", "catalog-groups.css",
            "inventory.js", "pagination.js", "recipe-planner-core.js", "recipe-planner.js", "recipe-planner.css",
            "pinyin.tsv" }) {
            try (InputStream input = WebAuth.class.getResourceAsStream("/webaccount/" + name)) {
                if (input == null) throw new IllegalStateException("missing_web_resource");
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] bytes = new byte[4096];
                for (int read; (read = input.read(bytes)) != -1;) output.write(bytes, 0, read);
                assets.put(name, output.toByteArray());
                assetTags.put(name, "W/\"" + PresentationData.hash(output.toByteArray()) + "\"");
            }
        }
        workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16), runnable -> {
            Thread thread = new Thread(runnable, "SinglePortAccountIO");
            thread.setDaemon(true);
            return thread;
        });
        active = this;
    }

    /** Only the game-side bridge calls this, using identity taken from the live server player. */
    public static void gameRequest(UUID uuid, String playerName, String payload, Consumer<String> callback) {
        WebAuth auth = active;
        if (auth == null) {
            callback.accept(error("web_unavailable"));
            return;
        }
        synchronized (auth.gamePending) {
            if (!auth.gamePending.add(uuid)) {
                callback.accept(error("login_busy"));
                return;
            }
        }
        try {
            auth.workers.execute(() -> {
                String result;
                try {
                    result = auth.service.game(uuid, playerName, payload);
                } catch (Exception failure) {
                    result = error(code(failure));
                } finally {
                    synchronized (auth.gamePending) {
                        auth.gamePending.remove(uuid);
                    }
                }
                callback.accept(result);
            });
        } catch (RejectedExecutionException failure) {
            synchronized (auth.gamePending) {
                auth.gamePending.remove(uuid);
            }
            callback.accept(error("login_busy"));
        }
    }

    public static boolean handle(ChannelHandlerContext context, FullHttpRequest request, String path) {
        WebAuth auth = active;
        return auth != null && auth.dispatch(context, request, path);
    }

    static String cookie(FullHttpRequest request, String name) {
        String found = "";
        for (String header : request.headers()
            .getAll("Cookie")) {
            for (String field : header.split(";")) {
                String[] pair = field.trim()
                    .split("=", 2);
                if (pair.length != 2 || !pair[0].equals(name)) continue;
                if (!found.isEmpty() || !pair[1].matches("[A-Za-z0-9_-]{43}"))
                    throw new IllegalArgumentException("invalid_cookie");
                found = pair[1];
            }
        }
        return found;
    }

    boolean dispatch(ChannelHandlerContext context, FullHttpRequest request, String path) {
        boolean device = path.equals("/api/v1/devices") || path.equals("/api/v1/device-types")
            || path.startsWith("/api/v1/devices/")
            || path.startsWith("/api/v1/catalog/")
            || path.startsWith("/api/v1/icons/");
        boolean api = path.startsWith("/api/v1/auth/") || path.startsWith("/auth/") || device;
        boolean page = path.equals("/") || path.startsWith("/webaccount/");
        if (!api && !page) return false;
        boolean head = HttpMethod.HEAD.equals(request.getMethod());
        if (context.pipeline()
            .get(SslHandler.class) == null) {
            if (path.equals("/") && (head || HttpMethod.GET.equals(request.getMethod()))
                && dev.gtnh.portprobe.ProbeTls.available()) {
                try {
                    redirect(context, requestOrigin(request) + "/");
                } catch (IllegalArgumentException invalid) {
                    reply(context, 400, "application/json", error("invalid_host"), null, head);
                }
                return true;
            }
            if (!api) return false;
            reply(context, 426, "application/json", error("https_required"), null, head);
            return true;
        }
        String origin;
        try {
            origin = requestOrigin(request);
        } catch (IllegalArgumentException invalid) {
            reply(context, 400, "application/json", error("invalid_host"), null, head);
            return true;
        }
        try {
            boolean get = HttpMethod.GET.equals(request.getMethod()) || head;
            if (get && page) {
                String name = path.equals("/") ? "index.html" : path.substring("/webaccount/".length());
                byte[] body = assets.get(name);
                String tag = assetTags.get(name);
                boolean unchanged = tag != null && tag.equals(
                    request.headers()
                        .get("If-None-Match"));
                replyBytesCookies(
                    context,
                    body == null ? 404 : unchanged ? 304 : 200,
                    name.endsWith(".png") ? "image/png"
                        : name.endsWith(".js") ? "application/javascript; charset=utf-8"
                            : name.endsWith(".css") ? "text/css; charset=utf-8"
                                : name.endsWith(".tsv") ? "text/plain; charset=utf-8" : "text/html; charset=utf-8",
                    body == null || unchanged ? new byte[0] : body,
                    new String[0],
                    head,
                    tag);
                return true;
            }
            String sessionToken = cookie(request, AuthService.SESSION_COOKIE);
            if (device) {
                AuthService.Session session = service.session(sessionToken);
                if (session == null) {
                    reply(context, 401, "application/json", error("login_required"), null, head);
                    return true;
                }
                if (get && path.matches("/api/v1/icons/[a-f0-9]{64}")) {
                    dev.gtnh.portprobe.api.web.WebPresentation
                        .image(session.uuid, path.substring("/api/v1/icons/".length()))
                        .whenComplete((bytes, failure) -> {
                            if (failure == null && service.session(sessionToken) == session)
                                replyBytes(context, 200, "image/png", bytes, null, head);
                            else reply(
                                context,
                                failure == null ? 401 : 404,
                                "application/json",
                                error("icon_unavailable"),
                                null,
                                head);
                        });
                    return true;
                }
                boolean action = HttpMethod.POST.equals(request.getMethod());
                if (!get && !action) {
                    reply(context, 405, "application/json", error("method_not_allowed"), null, head);
                    return true;
                }
                JsonObject input = new JsonObject();
                if (action) {
                    if (!sameOrigin(request, origin) || !AuthService.equal(
                        session.csrf,
                        request.headers()
                            .get("X-CSRF-Token") == null ? ""
                                : request.headers()
                                    .get("X-CSRF-Token"))) {
                        reply(context, 403, "application/json", error("invalid_csrf"), null, false);
                        return true;
                    }
                    if (request.content()
                        .readableBytes() > 65536
                        || !"application/json".equals(
                            request.headers()
                                .get("Content-Type")))
                        throw new IllegalArgumentException("invalid_request");
                    input = new JsonParser().parse(
                        request.content()
                            .toString(StandardCharsets.UTF_8))
                        .getAsJsonObject();
                } else {
                    for (java.util.Map.Entry<String, java.util.List<String>> field : new io.netty.handler.codec.http.QueryStringDecoder(
                        request.getUri()).parameters()
                            .entrySet()) {
                        if (field.getKey()
                            .length() > 64
                            || field.getValue()
                                .size() != 1
                            || field.getValue()
                                .get(0)
                                .length() > 200)
                            throw new IllegalArgumentException("invalid_request");
                        input.addProperty(
                            field.getKey(),
                            field.getValue()
                                .get(0));
                    }
                }
                WebPlatform
                    .request(
                        new WebUser(session.uuid, session.playerName),
                        path,
                        input,
                        action,
                        () -> context.channel()
                            .isActive() && service.session(sessionToken) == session)
                    .whenComplete((data, failure) -> {
                        if (failure == null) reply(context, 200, "application/json", data.toString(), null, head);
                        else {
                            Throwable cause = failure instanceof java.util.concurrent.CompletionException
                                ? failure.getCause()
                                : failure;
                            String reason = cause instanceof Exception ? code((Exception) cause) : "request_failed";
                            reply(
                                context,
                                cause instanceof WebFailure ? ((WebFailure) cause).status
                                    : reason.equals("not_found") ? 404
                                        : reason.equals("forbidden") ? 403
                                            : reason.equals("web_busy") ? 429
                                                : reason.equals("device_unavailable") ? 503 : 400,
                                "application/json",
                                error(reason),
                                null,
                                head);
                        }
                    });
                return true;
            }
            if (get && path.equals("/api/v1/auth/me")) {
                AuthService.Session session = service.session(sessionToken);
                JsonObject json = identity(session);
                json.addProperty("remembered", !cookie(request, AuthService.REMEMBER_COOKIE).isEmpty());
                reply(context, 200, "application/json", json.toString(), null, head);
                return true;
            }
            if (!path.equals("/api/v1/auth/start") && !path.equals("/api/v1/auth/finish")
                && !path.equals("/api/v1/auth/logout")
                && !path.equals("/api/v1/auth/resume")) {
                reply(context, 404, "application/json", error("not_found"), null, head);
                return true;
            }
            if (!HttpMethod.POST.equals(request.getMethod())) {
                reply(context, 405, "application/json", error("method_not_allowed"), null, head);
                return true;
            }
            if (!sameOrigin(request, origin)) {
                reply(context, 403, "application/json", error("invalid_origin"), null, false);
                return true;
            }
            String rawType = request.headers()
                .get("Content-Type");
            String type = rawType == null ? "" : rawType.split(";", 2)[0].trim();
            if (!type.equalsIgnoreCase("application/json") || request.content()
                .readableBytes() > 4096) {
                reply(context, 400, "application/json", error("invalid_request"), null, false);
                return true;
            }
            JsonObject input = new JsonParser().parse(
                request.content()
                    .toString(StandardCharsets.UTF_8))
                .getAsJsonObject();
            String browser = cookie(request, AuthService.PENDING_COOKIE);
            String remembered = cookie(request, AuthService.REMEMBER_COOKIE);
            java.net.SocketAddress remote = context.channel()
                .remoteAddress();
            String source = remote instanceof java.net.InetSocketAddress
                ? ((java.net.InetSocketAddress) remote).getAddress()
                    .getHostAddress()
                : "local";
            // Everything captured above is immutable; FullHttpRequest is released after dispatch.
            try {
                workers.execute(() -> post(context, path, input, browser, source, sessionToken, remembered));
            } catch (RejectedExecutionException failure) {
                reply(context, 503, "application/json", error("login_busy"), null, false);
            }
        } catch (WebFailure failure) {
            reply(context, failure.status, "application/json", error(failure.getMessage()), null, head);
        } catch (Exception failure) {
            reply(context, 400, "application/json", error("invalid_request"), null, head);
        }
        return true;
    }

    private static boolean sameOrigin(FullHttpRequest request, String origin) {
        try {
            return request.headers()
                .getAll("Origin")
                .size() == 1 && origin.equals(
                    WebAddress.httpsOrigin(
                        request.headers()
                            .get("Origin")));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private void post(ChannelHandlerContext context, String path, JsonObject input, String browser, String source,
        String previousSession, String remembered) {
        try {
            if (path.endsWith("/resume")) {
                AuthService.Resume resumed = service.resume(remembered, source, previousSession);
                JsonObject json = identity(resumed.session);
                json.addProperty("remembered", !resumed.rememberCode.isEmpty());
                java.util.List<String> cookies = new java.util.ArrayList<>();
                if (resumed.session != null && !resumed.session.token.equals(previousSession))
                    cookies.add(setCookie(AuthService.SESSION_COOKIE, resumed.session.token, 86400));
                cookies.add(
                    setCookie(
                        AuthService.REMEMBER_COOKIE,
                        resumed.rememberCode,
                        resumed.rememberCode.isEmpty() ? 0 : (int) (AuthService.REMEMBER_TTL / 1000)));
                replyCookies(context, 200, json.toString(), cookies.toArray(new String[0]));
            } else if (path.endsWith("/start")) {
                AuthService.Attempt attempt = service.begin(
                    AuthService.field(input, "username", 32),
                    AuthService.field(input, "nonce", 100),
                    source,
                    browser);
                reply(
                    context,
                    200,
                    "application/json",
                    service.challenge(attempt)
                        .toString(),
                    setCookie(AuthService.PENDING_COOKIE, attempt.browser, 120),
                    false);
            } else if (path.endsWith("/finish")) {
                String id = AuthService.field(input, "attempt", 100);
                boolean remember = false;
                if (input.has("remember")) {
                    if (!input.get("remember")
                        .isJsonPrimitive()
                        || !input.getAsJsonPrimitive("remember")
                            .isBoolean())
                        throw new IllegalArgumentException("invalid_request");
                    remember = input.get("remember")
                        .getAsBoolean();
                }
                // Return the SCRAM server signature only after a valid client proof.
                AuthService.Login login = service.finish(
                    id,
                    browser,
                    source,
                    AuthService.field(input, "proof", 100),
                    previousSession,
                    remember,
                    remembered);
                JsonObject json = new JsonObject();
                json.addProperty("ok", true);
                json.addProperty("serverProof", login.serverProof);
                replyCookies(
                    context,
                    200,
                    json.toString(),
                    new String[] { setCookie(AuthService.SESSION_COOKIE, login.session.token, 86400),
                        setCookie(
                            AuthService.REMEMBER_COOKIE,
                            login.rememberCode,
                            remember ? (int) (AuthService.REMEMBER_TTL / 1000) : 0),
                        setCookie(AuthService.PENDING_COOKIE, "", 0) });
            } else {
                if (!service.logout(previousSession, AuthService.field(input, "csrf", 100), remembered))
                    throw new IllegalArgumentException("invalid_csrf");
                replyCookies(
                    context,
                    200,
                    "{\"ok\":true}",
                    new String[] { setCookie(AuthService.SESSION_COOKIE, "", 0),
                        setCookie(AuthService.REMEMBER_COOKIE, "", 0), setCookie(AuthService.PENDING_COOKIE, "", 0) });
            }
        } catch (Exception failure) {
            String code = code(failure);
            reply(
                context,
                code.equals("rate_limited") ? 429 : code.equals("login_busy") ? 503 : 403,
                "application/json",
                error(code),
                null,
                false);
        }
    }

    private static String setCookie(String name, String value, int age) {
        return name + "=" + value + "; Path=/; Max-Age=" + age + "; Secure; HttpOnly; SameSite=Strict";
    }

    private static JsonObject identity(AuthService.Session session) {
        JsonObject json = new JsonObject();
        json.addProperty("authenticated", session != null);
        if (session != null) {
            json.addProperty("uuid", session.uuid.toString());
            json.addProperty("name", session.playerName);
            json.addProperty("username", session.username);
            json.addProperty("csrf", session.csrf);
        }
        return json;
    }

    private static void replyCookies(ChannelHandlerContext context, int status, String body, String[] cookies) {
        replyBytesCookies(context, status, "application/json", body.getBytes(StandardCharsets.UTF_8), cookies, false);
    }

    private static String requestOrigin(FullHttpRequest request) {
        if (request.headers()
            .getAll("Host")
            .size() != 1) throw new IllegalArgumentException("invalid_host");
        return WebAddress.requestOrigin(
            request.headers()
                .get("Host"));
    }

    private static void redirect(ChannelHandlerContext context, String location) {
        DefaultFullHttpResponse response = new DefaultFullHttpResponse(
            HttpVersion.HTTP_1_1,
            HttpResponseStatus.TEMPORARY_REDIRECT,
            Unpooled.EMPTY_BUFFER);
        response.headers()
            .set("Location", location);
        response.headers()
            .set("Content-Length", 0);
        response.headers()
            .set("Connection", "close");
        response.headers()
            .set("Cache-Control", "no-store");
        response.headers()
            .set("Referrer-Policy", "no-referrer");
        ProbeHttpHandler.respond(context, response);
    }

    static String code(Exception failure) {
        if (failure instanceof IllegalArgumentException && failure.getMessage() != null
            && failure.getMessage()
                .matches("[a-z_]{3,40}"))
            return failure.getMessage();
        return "request_failed";
    }

    private static String error(String code) {
        JsonObject json = new JsonObject();
        json.addProperty("error", code);
        return json.toString();
    }

    private static void reply(ChannelHandlerContext context, int status, String type, String body, String cookie,
        boolean head) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        replyBytes(context, status, type + "; charset=utf-8", bytes, cookie, head);
    }

    private static void replyBytes(ChannelHandlerContext context, int status, String type, byte[] bytes, String cookie,
        boolean head) {
        replyBytesCookies(context, status, type, bytes, cookie == null ? new String[0] : new String[] { cookie }, head);
    }

    private static void replyBytesCookies(ChannelHandlerContext context, int status, String type, byte[] bytes,
        String[] cookies, boolean head) {
        replyBytesCookies(context, status, type, bytes, cookies, head, null);
    }

    private static void replyBytesCookies(ChannelHandlerContext context, int status, String type, byte[] bytes,
        String[] cookies, boolean head, String tag) {
        DefaultFullHttpResponse response = new DefaultFullHttpResponse(
            HttpVersion.HTTP_1_1,
            HttpResponseStatus.valueOf(status),
            head ? Unpooled.EMPTY_BUFFER : Unpooled.wrappedBuffer(bytes));
        response.headers()
            .set("Content-Type", type);
        response.headers()
            .set("Content-Length", bytes.length);
        response.headers()
            .set("Connection", "close");
        response.headers()
            .set("Cache-Control", type.equals("image/png") && status == 200 ? "private, max-age=86400" : "no-store");
        response.headers()
            .set("X-Content-Type-Options", "nosniff");
        response.headers()
            .set("Referrer-Policy", "no-referrer");
        response.headers()
            .set(
                "Content-Security-Policy",
                "default-src 'none'; script-src 'self'; worker-src 'self'; connect-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
        if (status == 304) response.headers()
            .remove("Content-Length");
        if (tag != null) {
            response.headers()
                .set("ETag", tag)
                .set("Cache-Control", "public, max-age=0, must-revalidate");
        }
        for (String cookie : cookies) response.headers()
            .add("Set-Cookie", cookie);
        if (status == 405) response.headers()
            .set("Allow", "POST");
        if (status == 429) response.headers()
            .set("Retry-After", "60");
        ProbeHttpHandler.respond(context, response);
    }

    @Override
    public void close() {
        if (active == this) active = null;
        service.clear();
        WebPlatform.clear();
        workers.shutdownNow();
    }
}
