package dev.gtnh.portprobe;

import java.nio.charset.StandardCharsets;
import java.util.List;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.handler.codec.http.HttpContentCompressor;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.ssl.SslHandler;

public final class ProtocolDetector extends ByteToMessageDecoder {

    private static final byte[][] METHODS = { "GET ".getBytes(StandardCharsets.US_ASCII),
        "HEAD ".getBytes(StandardCharsets.US_ASCII), "POST ".getBytes(StandardCharsets.US_ASCII),
        "PUT ".getBytes(StandardCharsets.US_ASCII), "DELETE ".getBytes(StandardCharsets.US_ASCII),
        "OPTIONS ".getBytes(StandardCharsets.US_ASCII), "PATCH ".getBytes(StandardCharsets.US_ASCII),
        "CONNECT ".getBytes(StandardCharsets.US_ASCII), "TRACE ".getBytes(StandardCharsets.US_ASCII) };

    private final ChannelHandler original;

    public ProtocolDetector(ChannelHandler original) {
        this.original = original;
    }

    @Override
    public void channelActive(ChannelHandlerContext context) {
        // The original Minecraft initializer runs after detection; replay activation exactly once then.
    }

    @Override
    protected void decode(ChannelHandlerContext context, ByteBuf input, List<Object> output) {
        boolean possibleHttp = false;
        int size = input.readableBytes();
        if (size == 0) return;
        int tls = clientHello(input);
        if (tls == 0) return;
        if (tls > 0) {
            SslHandler handler = ProbeTls.handler();
            ProbeSettings.tls(
                context.channel()
                    .remoteAddress(),
                handler == null ? "certificate_not_configured" : "client_hello_detected");
            if (handler == null) {
                input.skipBytes(size);
                context.close();
                return;
            }
            handler.handshakeFuture()
                .addListener(
                    future -> ProbeSettings.tls(
                        context.channel()
                            .remoteAddress(),
                        future.isSuccess() ? "handshake_succeeded" : "handshake_failed"));
            context.pipeline()
                .addAfter(context.name(), "http_probe_tls", handler);
            installHttp(context, "http_probe_tls");
            context.pipeline()
                .remove(this);
            return;
        }
        for (byte[] method : METHODS) {
            boolean matches = true;
            for (int i = 0; i < Math.min(size, method.length); i++) {
                if (input.getByte(input.readerIndex() + i) != method[i]) {
                    matches = false;
                    break;
                }
            }
            if (!matches) continue;
            if (size >= method.length) {
                ProbeSettings.detected(
                    context.channel()
                        .remoteAddress());
                installHttp(context, context.name());
                context.pipeline()
                    .remove(this);
                return;
            }
            possibleHttp = true;
        }
        if (possibleHttp) return;

        // Install the original initializer only for Minecraft. HTTP never creates a NetworkManager.
        context.pipeline()
            .remove("http_probe_timeout");
        context.pipeline()
            .addLast("http_probe_minecraft", original);
        // Netty 4.0 initializes ChannelInitializer on registration, not handlerAdded.
        context.fireChannelRegistered();
        if (context.channel()
            .isActive()) context.fireChannelActive();
        // ByteToMessageDecoder forwards its unread cumulative bytes on removal.
        context.pipeline()
            .remove(this);
    }

    // -1: Minecraft/HTTP; 0: incomplete TLS prefix; 1: TLS handshake record starting with ClientHello.
    private static int clientHello(ByteBuf input) {
        int size = input.readableBytes();
        int start = input.readerIndex();
        if (input.getUnsignedByte(start) != 22) return -1;
        if (size < 2) return 0;
        // A Minecraft packet of length 22 starts with packet ID 0, not TLS's version major 3.
        if (input.getUnsignedByte(start + 1) != 3) return -1;
        if (size < 3) return 0;
        int minor = input.getUnsignedByte(start + 2);
        if (minor < 1 || minor > 3) return -1;
        if (size < 5) return 0;
        int recordLength = input.getUnsignedShort(start + 3);
        if (recordLength < 1 || recordLength > 16384) return -1;
        if (size < 6) return 0;
        if (input.getUnsignedByte(start + 5) != 1) return -1;
        // Handshake messages may span TLS records; only inspect bytes contained in the first record.
        if (recordLength >= 4) {
            if (size < 9) return 0;
            int helloLength = input.getUnsignedMedium(start + 6);
            if (helloLength < 41 || helloLength > 131072) return -1;
        }
        if (recordLength >= 6) {
            if (size < 11) return 0;
            if (input.getUnsignedByte(start + 9) != 3) return -1;
            int helloMinor = input.getUnsignedByte(start + 10);
            if (helloMinor < 1 || helloMinor > 3) return -1;
        }
        return 1;
    }

    private static void installHttp(ChannelHandlerContext context, String previous) {
        context.pipeline()
            .addAfter(previous, "http_probe_codec", new HttpServerCodec(8192, 8192, 4096));
        context.pipeline()
            .addAfter("http_probe_codec", "http_probe_body", new HttpObjectAggregator(65536));
        context.pipeline()
            .addAfter("http_probe_body", "http_probe_compression", new HttpContentCompressor(6) {

                @Override
                protected Result beginEncode(HttpResponse response, String accepted) throws Exception {
                    if (response instanceof io.netty.handler.codec.http.FullHttpResponse
                        && !((io.netty.handler.codec.http.FullHttpResponse) response).content()
                            .isReadable())
                        return null;
                    String type = response.headers()
                        .get("Content-Type");
                    if (type == null || !(type.startsWith("text/") || type.startsWith("application/json")
                        || type.startsWith("application/javascript"))) return null;
                    response.headers()
                        .set("Vary", "Accept-Encoding");
                    return super.beginEncode(response, accepted);
                }
            });
        context.pipeline()
            .addAfter("http_probe_compression", "http_probe_request", new ProbeHttpHandler());
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext context, Throwable error) {
        context.close();
    }
}
