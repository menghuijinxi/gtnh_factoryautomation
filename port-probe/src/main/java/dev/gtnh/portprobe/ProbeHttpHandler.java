package dev.gtnh.portprobe;

import java.nio.charset.StandardCharsets;

import dev.gtnh.portprobe.auth.WebAuth;
import dev.gtnh.portprobe.cert.CertificateManager;
import dev.gtnh.portprobe.updates.UpdateHttp;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.handler.ssl.SslHandler;

public final class ProbeHttpHandler extends SimpleChannelInboundHandler<FullHttpRequest> {

    private boolean answered;
    private static final String PAGE = "<!doctype html><html lang=\"zh-CN\"><meta charset=\"utf-8\">"
        + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
        + "<title>同端口 %s 测试</title><style>body{font:18px system-ui;margin:60px auto;padding:0 24px;max-width:760px;line-height:1.7;background:#f4f7fa;color:#203040}"
        + "article{background:white;padding:32px;border-radius:16px}h1{color:#15803d}a{color:#2563eb}</style>"
        + "<article><h1>同端口 %s 访问成功</h1><p>你已通过 Minecraft 的 TCP 端口访问到服务器中的测试 mod。</p>"
        + "<p>版本："
        + ProbeSettings.VERSION
        + "</p><p><a href=\"/api/v1/status\">查看状态接口</a></p>"
        + "<p>后续可在此基础上增加 AE 网页操作。</p></article></html>";

    @Override
    protected void channelRead0(ChannelHandlerContext context, FullHttpRequest request) {
        // Every response closes the connection. Ignore pipelined requests while an async download runs.
        if (answered) return;
        answered = true;
        boolean https = context.pipeline()
            .get(SslHandler.class) != null;
        HttpResponseStatus status = HttpResponseStatus.OK;
        String contentType = "application/json; charset=utf-8";
        String body;
        boolean head = HttpMethod.HEAD.equals(request.getMethod());
        boolean unsupported = !head && !HttpMethod.GET.equals(request.getMethod());
        if (!request.getDecoderResult()
            .isSuccess()) {
            status = HttpResponseStatus.BAD_REQUEST;
            body = "{\"error\":\"bad_request\"}";
        } else {
            String path;
            try {
                path = new QueryStringDecoder(request.getUri()).path();
            } catch (IllegalArgumentException error) {
                reply(context, head, HttpResponseStatus.BAD_REQUEST, contentType, "{\"error\":\"bad_request\"}", false);
                return;
            }
            if (WebAuth.handle(context, request, path)) return;
            if (unsupported) {
                reply(
                    context,
                    head,
                    HttpResponseStatus.METHOD_NOT_ALLOWED,
                    contentType,
                    "{\"error\":\"method_not_allowed\"}",
                    true);
                return;
            }
            if (UpdateHttp.handle(context, path, head)) return;
            if ("/".equals(path)) {
                contentType = "text/html; charset=utf-8";
                body = String.format(PAGE, https ? "HTTPS" : "HTTP", https ? "HTTPS" : "HTTP");
            } else if ("/api/v1/status".equals(path)) {
                body = "{\"ok\":true,\"mod\":\"singleporthttpprobe\",\"version\":\"" + ProbeSettings.VERSION
                    + "\",\"minecraft\":\"1.7.10\",\"transport\":\""
                    + (https ? "https" : "http")
                    + "\",\"tlsAvailable\":"
                    + ProbeTls.available()
                    + ",\"certificateState\":\""
                    + CertificateManager.state
                    + "\",\"sharedMinecraftPort\":true}";
            } else {
                status = HttpResponseStatus.NOT_FOUND;
                body = "{\"error\":\"not_found\"}";
            }
        }
        ProbeSettings.request(
            context.channel()
                .remoteAddress(),
            request.getMethod()
                .name(),
            status.code());
        reply(context, head, status, contentType, body, unsupported);
    }

    private static void reply(ChannelHandlerContext context, boolean head, HttpResponseStatus status,
        String contentType, String body, boolean unsupported) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        DefaultFullHttpResponse response = new DefaultFullHttpResponse(
            HttpVersion.HTTP_1_1,
            status,
            head ? Unpooled.EMPTY_BUFFER : Unpooled.wrappedBuffer(bytes));
        response.headers()
            .set("Content-Type", contentType);
        response.headers()
            .set("Content-Length", bytes.length);
        response.headers()
            .set("Connection", "close");
        response.headers()
            .set("Cache-Control", "no-store");
        response.headers()
            .set("X-Content-Type-Options", "nosniff");
        response.headers()
            .set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'");
        if (unsupported) response.headers()
            .set("Allow", "GET, HEAD");
        context.writeAndFlush(response)
            .addListener(ChannelFutureListener.CLOSE);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext context, Throwable error) {
        context.close();
    }
}
