package org.jfxvnc.net.rfb.codec.security.tight;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.ReplayingDecoder;
import java.util.ArrayList;
import java.util.List;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decodes the TightVNC Security Type ({@code 16}) handshake: tunnel negotiation, auth capability
 * negotiation ({@code NONE} or {@code VNC_Auth}), and optional 16-byte VNC Auth challenge.
 */
public class TightSecurityDecoder extends ReplayingDecoder<TightSecurityDecoder.State>
    implements RfbSecurityDecoder {

  private static final Logger logger = LoggerFactory.getLogger(TightSecurityDecoder.class);

  private static final int NO_TUNNEL = 0;
  private static final int TIGHT_AUTH_SRP6_DUAL = 1133;
  private static final int MAX_CAPABILITIES = 256;

  enum State {
    TUNNELS,
    AUTH_TYPES,
    VNC_CHALLENGE
  }

  public TightSecurityDecoder() {
    super(State.TUNNELS);
  }

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    switch (state()) {
      case TUNNELS -> {
        int numTunnels = in.readInt();
        if (numTunnels < 0 || numTunnels > MAX_CAPABILITIES) {
          throw new AuthenticationException(
              VncErrorCode.AUTH_TYPE_NOT_SUPPORTED,
              "Tight tunnel count",
              Integer.toString(numTunnels));
        }
        if (numTunnels > 0) {
          List<Integer> offeredTunnels = new ArrayList<>(numTunnels);
          for (int i = 0; i < numTunnels; i++) {
            int tunnelType = in.readInt();
            in.skipBytes(12);
            offeredTunnels.add(tunnelType);
          }
          if (!offeredTunnels.contains(NO_TUNNEL)) {
            throw new AuthenticationException(
                VncErrorCode.AUTH_TYPE_NOT_SUPPORTED, "NO_TUNNEL (0)", offeredTunnels.toString());
          }
          ctx.writeAndFlush(ctx.alloc().buffer(4, 4).writeInt(NO_TUNNEL));
        }
        logger.debug("Tight security tunnels offered: {}", numTunnels);
        checkpoint(State.AUTH_TYPES);
      }
      case AUTH_TYPES -> {
        int numAuth = in.readInt();
        if (numAuth < 0 || numAuth > MAX_CAPABILITIES) {
          throw new AuthenticationException(
              VncErrorCode.AUTH_TYPE_NOT_SUPPORTED, "Tight auth count", Integer.toString(numAuth));
        }
        if (numAuth == 0) {
          logger.debug("Tight security requires no authentication");
          removeSecurityHandlers(ctx);
          return;
        }
        List<Integer> offered = new ArrayList<>(numAuth);
        for (int i = 0; i < numAuth; i++) {
          int code = in.readInt();
          byte[] capInfo = new byte[12];
          in.readBytes(capInfo);
          String vendorSig = new String(capInfo, java.nio.charset.StandardCharsets.US_ASCII);
          logger.debug("Tight auth capability: code={} vendor/sig='{}'", code, vendorSig);
          offered.add(code);
        }
        logger.debug("Tight security auth types offered: {}", offered);

        int chosen;
        if (offered.contains(SecurityType.VNC_Auth.getType())) {
          chosen = SecurityType.VNC_Auth.getType();
        } else if (offered.contains(SecurityType.NONE.getType())) {
          chosen = SecurityType.NONE.getType();
        } else if (offered.contains(TIGHT_AUTH_SRP6_DUAL)) {
          throw new AuthenticationException(VncErrorCode.AUTH_TIGHT_SRP6A_NOT_SUPPORTED);
        } else {
          throw new AuthenticationException(
              VncErrorCode.AUTH_TYPE_NOT_SUPPORTED, SecurityType.Tight, offered.toString());
        }

        ctx.writeAndFlush(ctx.alloc().buffer(4, 4).writeInt(chosen));
        if (chosen == SecurityType.VNC_Auth.getType()) {
          checkpoint(State.VNC_CHALLENGE);
        } else {
          removeSecurityHandlers(ctx);
        }
      }
      case VNC_CHALLENGE -> {
        byte[] challenge = new byte[16];
        in.readBytes(challenge);
        out.add(new TightSecurityMessage(challenge));
      }
    }
  }

  private void removeSecurityHandlers(ChannelHandlerContext ctx) {
    ChannelPipeline p = ctx.pipeline();
    if (p.get("rfb-security-encoder") != null) {
      p.remove("rfb-security-encoder");
    }
    p.remove(this);
  }
}
