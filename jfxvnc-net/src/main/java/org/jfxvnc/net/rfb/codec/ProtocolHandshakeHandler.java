package org.jfxvnc.net.rfb.codec;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import java.util.Arrays;
import org.jfxvnc.net.rfb.codec.decoder.ProtocolVersionDecoder;
import org.jfxvnc.net.rfb.codec.handshaker.RfbClientHandshaker;
import org.jfxvnc.net.rfb.codec.handshaker.RfbClientHandshakerFactory;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityResultEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityTypesEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.ServerInitEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.SharedEvent;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityHandshakerFactory;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityMessage;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ProtocolHandshakeHandler extends ChannelInboundHandlerAdapter {

  private static Logger logger = LoggerFactory.getLogger(ProtocolHandshakeHandler.class);

  private RfbClientHandshaker handshaker;

  private RfbSecurityHandshaker secHandshaker;

  private final ProtocolConfiguration config;

  public ProtocolHandshakeHandler(ProtocolConfiguration config) {
    this.config = config;
  }

  @Override
  public void channelActive(final ChannelHandlerContext ctx) throws Exception {
    ctx.pipeline().addBefore(ctx.name(), "rfb-version-decoder", new ProtocolVersionDecoder());
    super.channelActive(ctx);
  }

  @Override
  public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
    switch (msg) {
      case ProtocolVersion version -> handleServerVersion(ctx, version);
      case SecurityTypesEvent secTypes -> handleSecurityTypes(ctx, secTypes);
      case RfbSecurityMessage secMsg -> handleSecurityMessage(ctx, secMsg);
      case SecurityResultEvent secResult -> handleSecurityResult(ctx, secResult);
      case ServerInitEvent init -> {
        handshaker.finishHandshake(ctx.channel(), config.getVersion());
        ChannelPipeline cp = ctx.pipeline();
        cp.fireUserEventTriggered(ProtocolState.HANDSHAKE_COMPLETE);
        cp.remove(this);
        cp.fireChannelRead(init);
      }
      default -> throw new ProtocolException(VncErrorCode.PROTOCOL_UNKNOWN_MESSAGE, msg);
    }
  }

  private void handleServerVersion(final ChannelHandlerContext ctx, ProtocolVersion version) {

    logger.debug("server version: {}", version);
    ProtocolVersion clientVersion = config.getVersion();
    if (version.isGreaterThan(clientVersion)) {
      logger.debug("set client version: {}", clientVersion);
      version = clientVersion;
    }

    RfbClientHandshakerFactory hsFactory = new RfbClientHandshakerFactory();
    handshaker = hsFactory.newRfbClientHandshaker(version);
    handshaker
        .handshake(ctx.channel())
        .addListener(future -> {
          if (!future.isSuccess()) {
            ctx.fireExceptionCaught(future.cause());
          } else {
            ctx.pipeline().fireUserEventTriggered(ProtocolState.HANDSHAKE_STARTED);
          }
        });
  }

  private void handleSecurityTypes(final ChannelHandlerContext ctx, SecurityTypesEvent msg) {

    SecurityType[] supportTypes = msg.securityTypes();
    if (supportTypes.length == 0) {
      ctx.fireExceptionCaught(new AuthenticationException(VncErrorCode.AUTH_NO_SECURITY_TYPES));
      return;
    }

    SecurityType userSecType = config.getSecurity();
    SecurityType selectedType = selectSecurityType(userSecType, supportTypes);
    if (selectedType == SecurityType.UNKNOWN) {
      ctx.fireExceptionCaught(
          new AuthenticationException(
              VncErrorCode.AUTH_TYPE_NOT_SUPPORTED, userSecType, Arrays.toString(supportTypes)));
      return;
    }

    if (selectedType == SecurityType.NONE) {
      logger.debug("none security type available");
      ctx.writeAndFlush(ctx.alloc().buffer(1, 1).writeByte(selectedType.getType()));
      ctx.pipeline().fireUserEventTriggered(SecurityType.NONE);
      if (handshaker != null && ProtocolVersion.RFB_3_7.equals(handshaker.getVersion())) {
        ctx.writeAndFlush(new SharedEvent(config.isShared()));
      }
      ctx.pipeline().fireUserEventTriggered(ProtocolState.SECURITY_COMPLETE);
      return;
    }

    RfbSecurityHandshakerFactory secFactory = new RfbSecurityHandshakerFactory();

    secHandshaker = secFactory.newRfbSecurityHandshaker(selectedType, config);
    if (secHandshaker == null) {
      ctx.fireExceptionCaught(
          new AuthenticationException(VncErrorCode.AUTH_TYPE_NOT_IMPLEMENTED, selectedType));
      return;
    }
    secHandshaker
        .handshake(ctx.channel(), msg.response())
        .addListener(future -> {
          if (future.isSuccess()) {
            ctx.pipeline().fireUserEventTriggered(selectedType);
            ctx.pipeline().fireUserEventTriggered(ProtocolState.SECURITY_STARTED);
          } else {
            ctx.fireExceptionCaught(future.cause());
          }
        });
  }

  private void handleSecurityMessage(
      final ChannelHandlerContext ctx, final RfbSecurityMessage msg) {
    msg.setCredentials(config);
    ctx.writeAndFlush(msg)
        .addListener(future -> {
          if (secHandshaker != null && !secHandshaker.isHandshakeComplete()) {
            secHandshaker.finishHandshake(ctx.channel(), msg);
          }
          if (!future.isSuccess()) {
            ctx.fireExceptionCaught(future.cause());
          }
        });
  }

  private void handleSecurityResult(
      final ChannelHandlerContext ctx, final SecurityResultEvent msg) {
    if (msg.passed()) {
      logger.debug("security passed: {}", msg);
      boolean sharedFlag = config.isShared();
      ctx.writeAndFlush(new SharedEvent(sharedFlag))
          .addListener(future -> {
            if (!future.isSuccess()) {
              ctx.fireExceptionCaught(future.cause());
            } else {
              ctx.pipeline().fireUserEventTriggered(ProtocolState.SECURITY_COMPLETE);
            }
          });
      return;
    }
    ctx.pipeline().fireUserEventTriggered(ProtocolState.SECURITY_FAILED);
    if (msg.throwable() != null) {
      ctx.fireExceptionCaught(msg.throwable());
    } else {
      ctx.fireExceptionCaught(new AuthenticationException(VncErrorCode.AUTH_FAILED));
    }
  }

  static SecurityType selectSecurityType(SecurityType requested, SecurityType[] offered) {
    if (offered == null || offered.length == 0) {
      return SecurityType.UNKNOWN;
    }
    if (requested == null || requested == SecurityType.AUTO) {
      SecurityType[] preferred = {
        SecurityType.VeNCrypt,
        SecurityType.TLS,
        SecurityType.APPLE_DH,
        SecurityType.Tight,
        SecurityType.VNC_Auth,
        SecurityType.NONE
      };
      for (SecurityType candidate : preferred) {
        if (Arrays.stream(offered).anyMatch(t -> t == candidate)) {
          return candidate;
        }
      }
      return SecurityType.UNKNOWN;
    }
    return Arrays.stream(offered).anyMatch(t -> t == requested) ? requested : SecurityType.UNKNOWN;
  }
}
