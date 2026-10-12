package dev.gtnh.portprobe.auth;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import dev.gtnh.portprobe.ProbeHooks;
import dev.gtnh.portprobe.ProbeTls;
import dev.gtnh.portprobe.TlsTestSupport;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;

/** A disposable localhost-only fixture, never packaged in either production mod. */
public final class BrowserSmokeServer {

    public static void main(String[] args) throws Exception {
        NioEventLoopGroup group = new NioEventLoopGroup(1);
        Channel listener = null;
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
            AuthService service = new AuthService(
                new AuthService.Options(""),
                new AccountStore(Files.createTempDirectory("gtnh-web-smoke-")),
                System::currentTimeMillis);
            AuthServiceTest.register(service, AuthServiceTest.PLAYER, "player");
            try (WebAuth auth = new WebAuth(service)) {
                System.out.println("BROWSER_SMOKE_URL=https://localhost:" + port + "/");
                System.out.println("Disposable account: player / " + AuthServiceTest.PASSWORD);
                new CountDownLatch(1).await(5, TimeUnit.MINUTES);
            }
        } finally {
            if (listener != null) listener.close()
                .sync();
            group.shutdownGracefully(0, 2, TimeUnit.SECONDS)
                .sync();
            ProbeTls.clear();
        }
    }
}
