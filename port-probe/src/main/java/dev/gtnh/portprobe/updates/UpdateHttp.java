package dev.gtnh.portprobe.updates;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import dev.gtnh.portprobe.ProbeSettings;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.DefaultHttpContent;
import io.netty.handler.codec.http.DefaultHttpResponse;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.LastHttpContent;
import io.netty.handler.timeout.WriteTimeoutHandler;

public final class UpdateHttp {

    private UpdateHttp() {}

    public static boolean handle(ChannelHandlerContext context, String path, boolean head) {
        if (!path.startsWith("/updates/v1/")) return false;
        UpdateRepository repository = UpdateRepository.active;
        if (repository == null) {
            json(
                context,
                head,
                HttpResponseStatus.SERVICE_UNAVAILABLE,
                "{\"error\":\"" + UpdateRepository.error + "\"}");
            return true;
        }
        if ("/updates/v1/manifest".equals(path) || "/updates/v1/key".equals(path)) {
            byte[] bytes = path.endsWith("/key") ? repository.publicKey : repository.envelope;
            reply(context, head, HttpResponseStatus.OK, "application/json; charset=utf-8", bytes);
            return true;
        }
        String prefix = "/updates/v1/objects/";
        if (!path.startsWith(prefix) || !path.substring(prefix.length())
            .matches("[0-9a-f]{64}")) {
            json(context, head, HttpResponseStatus.NOT_FOUND, "{\"error\":\"not_found\"}");
            return true;
        }
        Path object = repository.object(path.substring(prefix.length()));
        if (object == null) {
            json(context, head, HttpResponseStatus.NOT_FOUND, "{\"error\":\"not_found\"}");
            return true;
        }
        // Disk reads and bandwidth waits run on bounded workers, never the server tick or Netty event loop.
        try {
            context.pipeline()
                .remove("http_probe_timeout");
            context.pipeline()
                .addLast("http_update_write_timeout", new WriteTimeoutHandler(30));
            UpdateRepository.IO.execute(() -> download(context, object, head));
        } catch (RejectedExecutionException busy) {
            json(context, head, HttpResponseStatus.SERVICE_UNAVAILABLE, "{\"error\":\"downloads_busy\"}");
        }
        return true;
    }

    private static void download(ChannelHandlerContext context, Path file, boolean head) {
        try (InputStream input = Files.newInputStream(file)) {
            long size = Files.size(file);
            DefaultHttpResponse response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
            headers(response, "application/java-archive", size);
            waitFor(context.writeAndFlush(response));
            if (!head) {
                byte[] buffer = new byte[65536];
                int count;
                long sent = 0;
                long start = System.nanoTime();
                while ((count = input.read(buffer)) >= 0 && context.channel()
                    .isActive()) {
                    byte[] chunk = java.util.Arrays.copyOf(buffer, count);
                    waitFor(context.writeAndFlush(new DefaultHttpContent(Unpooled.wrappedBuffer(chunk))));
                    sent += count;
                    long wait = sent * 1000000000L / ProbeSettings.downloadBytesPerSecond - (System.nanoTime() - start);
                    if (wait > 0) TimeUnit.NANOSECONDS.sleep(wait);
                }
            }
            context.writeAndFlush(LastHttpContent.EMPTY_LAST_CONTENT)
                .addListener(ChannelFutureListener.CLOSE);
        } catch (Exception failure) {
            context.close();
        }
    }

    private static void waitFor(ChannelFuture future) throws Exception {
        if (!future.await(30, TimeUnit.SECONDS) || !future.isSuccess())
            throw new java.io.IOException("Download write failed");
    }

    private static void json(ChannelHandlerContext context, boolean head, HttpResponseStatus status, String body) {
        reply(
            context,
            head,
            status,
            "application/json; charset=utf-8",
            body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void reply(ChannelHandlerContext context, boolean head, HttpResponseStatus status, String type,
        byte[] bytes) {
        DefaultFullHttpResponse response = new DefaultFullHttpResponse(
            HttpVersion.HTTP_1_1,
            status,
            head ? Unpooled.EMPTY_BUFFER : Unpooled.wrappedBuffer(bytes));
        headers(response, type, bytes.length);
        context.writeAndFlush(response)
            .addListener(ChannelFutureListener.CLOSE);
    }

    private static void headers(HttpResponse response, String type, long size) {
        response.headers()
            .set("Content-Type", type)
            .set("Content-Length", size)
            .set("Connection", "close")
            .set("Cache-Control", "no-store")
            .set("X-Content-Type-Options", "nosniff");
    }
}
