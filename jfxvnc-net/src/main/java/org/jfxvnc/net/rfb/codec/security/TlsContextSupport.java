package org.jfxvnc.net.rfb.codec.security;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.SslHandler;
import io.netty.handler.ssl.util.InsecureTrustManagerFactory;
import javax.net.ssl.SSLException;
import javax.net.ssl.TrustManagerFactory;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

/**
 * Shared Netty {@link SslContext} helper supporting optional system/custom certificate verification
 * for direct SSL, VeNCrypt TLS/X509, and standalone RFB TLS (security type 18).
 */
public final class TlsContextSupport {

  private static volatile SslContext insecureContext;

  private TlsContextSupport() {}

  public static SslContext buildClientSslContext(ProtocolConfiguration config) throws SSLException {
    if (config != null) {
      TrustManagerFactory custom = config.getTrustManagerFactory();
      if (custom != null) {
        return SslContextBuilder.forClient().trustManager(custom).build();
      }
      if (config.isVerifyTlsCertificate()) {
        return SslContextBuilder.forClient().build();
      }
    }
    return getInsecureContext();
  }

  public static SslHandler newClientSslHandler(
      ChannelHandlerContext ctx, ProtocolConfiguration config) throws SSLException {
    SslContext sslCtx = buildClientSslContext(config);
    if (config != null && config.getHost() != null && !config.getHost().isBlank()) {
      int port = config.getPort() > 0 ? config.getPort() : ProtocolConfiguration.DEFAULT_PORT;
      return sslCtx.newHandler(ctx.alloc(), config.getHost(), port);
    }
    return sslCtx.newHandler(ctx.alloc());
  }

  public static void installTlsIfAbsent(
      ChannelHandlerContext ctx, String handlerName, ProtocolConfiguration config)
      throws SSLException {
    ChannelPipeline p = ctx.pipeline();
    if (p.get(SslHandler.class) != null) {
      return;
    }
    p.addFirst(handlerName, newClientSslHandler(ctx, config));
  }

  private static SslContext getInsecureContext() throws SSLException {
    SslContext ctx = insecureContext;
    if (ctx == null) {
      synchronized (TlsContextSupport.class) {
        ctx = insecureContext;
        if (ctx == null) {
          ctx =
              SslContextBuilder.forClient()
                  .trustManager(InsecureTrustManagerFactory.INSTANCE)
                  .build();
          insecureContext = ctx;
        }
      }
    }
    return ctx;
  }
}
