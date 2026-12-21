package org.jfxvnc.net.rfb.codec;

import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.socket.SocketChannel;
import io.netty.handler.logging.LogLevel;
import io.netty.handler.logging.LoggingHandler;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.util.InsecureTrustManagerFactory;
import javax.net.ssl.SSLException;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ProtocolInitializer extends ChannelInitializer<SocketChannel> {

  private static final Logger logger = LoggerFactory.getLogger(ProtocolInitializer.class);
  private static final LoggingHandler TRACE_LOGGING_HANDLER = new LoggingHandler(LogLevel.TRACE);
  private static volatile SslContext sharedClientSslContext;

  private final RenderProtocol render;
  private final ProtocolConfiguration config;

  public ProtocolInitializer(RenderProtocol render, ProtocolConfiguration config) {
    this.render = render;
    this.config = config;
  }

  @Override
  public void initChannel(SocketChannel ch) throws Exception {
    ChannelPipeline pipeline = ch.pipeline();
    if (config.isSsl()) {
      SslContext sslCtx = getOrCreateClientSslContext();
      String host = config.getHost();
      int port = config.getPort() > 0 ? config.getPort() : ProtocolConfiguration.DEFAULT_PORT;
      if (host != null && !host.isBlank()) {
        pipeline.addLast("ssl-handler", sslCtx.newHandler(ch.alloc(), host, port));
      } else {
        pipeline.addLast("ssl-handler", sslCtx.newHandler(ch.alloc()));
      }
    }
    if (logger.isTraceEnabled()) {
      pipeline.addLast("trace-logger", TRACE_LOGGING_HANDLER);
    }
    pipeline.addLast("rfb-protocol-handler", new ProtocolHandler(render, config));
  }

  private static SslContext getOrCreateClientSslContext() throws SSLException {
    SslContext ctx = sharedClientSslContext;
    if (ctx == null) {
      synchronized (ProtocolInitializer.class) {
        ctx = sharedClientSslContext;
        if (ctx == null) {
          ctx =
              SslContextBuilder.forClient()
                  .trustManager(InsecureTrustManagerFactory.INSTANCE)
                  .build();
          sharedClientSslContext = ctx;
        }
      }
    }
    return ctx;
  }
}
