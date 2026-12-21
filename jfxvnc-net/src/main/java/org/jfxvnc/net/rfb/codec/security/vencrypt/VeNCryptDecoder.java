package org.jfxvnc.net.rfb.codec.security.vencrypt;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.ReplayingDecoder;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.SslHandler;
import io.netty.handler.ssl.util.InsecureTrustManagerFactory;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.SSLException;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VeNCryptDecoder extends ReplayingDecoder<VeNCryptDecoder.State>
    implements RfbSecurityDecoder {

  private static final Logger logger = LoggerFactory.getLogger(VeNCryptDecoder.class);

  private static final List<VeNCryptSubType> PREFERRED_ORDER =
      List.of(
          VeNCryptSubType.X509_VNC,
          VeNCryptSubType.TLS_VNC,
          VeNCryptSubType.X509_PLAIN,
          VeNCryptSubType.TLS_PLAIN,
          VeNCryptSubType.X509_NONE,
          VeNCryptSubType.TLS_NONE,
          VeNCryptSubType.PLAIN);

  enum State {
    VERSION,
    VERSION_ACK,
    SUBTYPES,
    VNC_CHALLENGE
  }

  private VeNCryptSubType chosenSubType = VeNCryptSubType.UNKNOWN;

  public VeNCryptDecoder() {
    super(State.VERSION);
  }

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    switch (state()) {
      case VERSION -> {
        int major = in.readUnsignedByte();
        int minor = in.readUnsignedByte();
        logger.debug("VeNCrypt server version: {}.{}", major, minor);
        // Negotiate VeNCrypt 0.2
        ctx.writeAndFlush(ctx.alloc().buffer(2, 2).writeByte(0).writeByte(2));
        checkpoint(State.VERSION_ACK);
      }
      case VERSION_ACK -> {
        int status = in.readUnsignedByte();
        if (status != 0) {
          throw new AuthenticationException(
              VncErrorCode.AUTH_FAILED_REASON, "VeNCrypt version not supported by server");
        }
        checkpoint(State.SUBTYPES);
      }
      case SUBTYPES -> {
        int count = in.readUnsignedByte();
        if (count == 0) {
          throw new AuthenticationException(VncErrorCode.AUTH_NO_SECURITY_TYPES);
        }
        List<VeNCryptSubType> offered = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
          VeNCryptSubType sub = VeNCryptSubType.valueOf(in.readInt());
          if (sub != VeNCryptSubType.UNKNOWN) {
            offered.add(sub);
          }
        }
        chosenSubType = selectBestSubType(offered);
        if (chosenSubType == VeNCryptSubType.UNKNOWN) {
          throw new AuthenticationException(
              VncErrorCode.AUTH_TYPE_NOT_SUPPORTED, "VeNCrypt", offered.toString());
        }
        logger.debug("VeNCrypt selected sub-type: {} (offered: {})", chosenSubType, offered);
        ctx.writeAndFlush(ctx.alloc().buffer(4, 4).writeInt(chosenSubType.getCode()));

        if (chosenSubType.usesTls()) {
          installTlsHandler(ctx);
        }

        if (chosenSubType.usesVncAuth()) {
          checkpoint(State.VNC_CHALLENGE);
        } else if (chosenSubType.usesPlainAuth()) {
          out.add(new VeNCryptSecurityMessage(chosenSubType, null));
        } else {
          // *_NONE: security handshake completes; server immediately sends SecurityResult
          ChannelPipeline p = ctx.pipeline();
          if (p.get("rfb-security-encoder") != null) {
            p.remove("rfb-security-encoder");
          }
          p.remove(this);
        }
      }
      case VNC_CHALLENGE -> {
        byte[] challenge = new byte[16];
        in.readBytes(challenge);
        out.add(new VeNCryptSecurityMessage(chosenSubType, challenge));
      }
    }
  }

  static VeNCryptSubType selectBestSubType(List<VeNCryptSubType> offered) {
    for (VeNCryptSubType preferred : PREFERRED_ORDER) {
      if (offered.contains(preferred)) {
        return preferred;
      }
    }
    return VeNCryptSubType.UNKNOWN;
  }

  private static void installTlsHandler(ChannelHandlerContext ctx) throws SSLException {
    ChannelPipeline p = ctx.pipeline();
    if (p.get(SslHandler.class) != null) {
      return;
    }
    SslContext sslCtx =
        SslContextBuilder.forClient().trustManager(InsecureTrustManagerFactory.INSTANCE).build();
    p.addFirst("rfb-vencrypt-ssl", sslCtx.newHandler(ctx.alloc()));
  }
}
