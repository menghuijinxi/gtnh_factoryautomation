package dev.gtnh.portprobe;

import java.nio.charset.StandardCharsets;
import java.util.List;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;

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
                context.pipeline()
                    .addAfter(context.name(), "http_probe_codec", new HttpServerCodec(4096, 8192, 4096));
                context.pipeline()
                    .addAfter("http_probe_codec", "http_probe_body", new HttpObjectAggregator(4096));
                context.pipeline()
                    .addAfter("http_probe_body", "http_probe_request", new ProbeHttpHandler());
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

    @Override
    public void exceptionCaught(ChannelHandlerContext context, Throwable error) {
        context.close();
    }
}
