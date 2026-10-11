package dev.gtnh.portprobe;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInitializer;
import io.netty.handler.timeout.ReadTimeoutHandler;

public final class ProbeHooks {

    private ProbeHooks() {}

    public static ChannelHandler wrap(final ChannelHandler original) {
        if (!ProbeSettings.enabled) return original;
        ProbeSettings.LOG.info("HTTP probe attached to the existing Minecraft TCP listener.");
        return new ChannelInitializer<Channel>() {

            @Override
            protected void initChannel(Channel channel) {
                channel.pipeline()
                    .addLast("http_probe_timeout", new ReadTimeoutHandler(10));
                channel.pipeline()
                    .addLast("http_probe_detect", new ProtocolDetector(original));
            }
        };
    }
}
