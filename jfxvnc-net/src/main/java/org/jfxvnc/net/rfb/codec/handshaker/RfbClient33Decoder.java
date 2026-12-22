package org.jfxvnc.net.rfb.codec.handshaker;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ReplayingDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityResultEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityTypesEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.ServerInitEvent;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthSecurityMessage;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.SecurityException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class RfbClient33Decoder extends ReplayingDecoder<RfbClient33Decoder.State>
    implements RfbClientDecoder {

  private static Logger logger = LoggerFactory.getLogger(RfbClient33Decoder.class);

  protected final Charset ASCII = StandardCharsets.US_ASCII;

  public RfbClient33Decoder() {
    super(State.SEC_TYPES);
  }

  enum State {
    SEC_TYPES,
    VNC_AUTH,
    SEC_RESULT,
    SERVER_INIT
  }

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    switch (state()) {
      case SEC_TYPES:
        int type = in.readInt();
        if (type == 0) {
          int reasonLen = in.readInt();
          if (reasonLen > 0) {
            byte[] reason = new byte[reasonLen];
            in.readBytes(reason);
            ctx.fireExceptionCaught(new ProtocolException(new String(reason, ASCII).trim()));
          } else {
            ctx.fireExceptionCaught(new ProtocolException(VncErrorCode.PROTOCOL_DECODE_ERROR));
          }
          return;
        }
        SecurityType securityType = SecurityType.valueOf(type);
        logger.debug("supported security type: {}", securityType);
        checkpoint(securityType == SecurityType.VNC_Auth ? State.VNC_AUTH : State.SERVER_INIT);
        out.add(new SecurityTypesEvent(false, securityType));
        break;
      case VNC_AUTH:
        byte[] challenge = new byte[16];
        in.readBytes(challenge);
        out.add(new VncAuthSecurityMessage(challenge));
        checkpoint(State.SEC_RESULT);
        break;
      case SEC_RESULT:
        int secResult = in.readInt();
        logger.debug("server login {}", secResult == 0 ? "succeed" : "failed");
        if (secResult == 1) {
          int length = in.readInt();
          if (length == 0) {
            out.add(
                new SecurityResultEvent(
                    false, new ProtocolException(VncErrorCode.PROTOCOL_DECODE_ERROR)));
            return;
          }
          byte[] text = new byte[length];
          in.readBytes(text);
          out.add(
              new SecurityResultEvent(
                  false,
                  new SecurityException(VncErrorCode.AUTH_FAILED_REASON, new String(text, ASCII))));
          return;
        }
        out.add(new SecurityResultEvent(true));
        checkpoint(State.SERVER_INIT);
        break;
      case SERVER_INIT:
        int fbWidth = in.readUnsignedShort();
        int fbHeight = in.readUnsignedShort();
        PixelFormat pf = parsePixelFormat(in);
        byte[] name = new byte[in.readInt()];
        in.readBytes(name);
        out.add(new ServerInitEvent(fbWidth, fbHeight, pf, new String(name, ASCII)));
        break;
      default:
        break;
    }
  }

  protected void decodeErrorMessage(ChannelHandlerContext ctx, ByteBuf in) {
    if (!in.isReadable()) {
      ctx.fireExceptionCaught(new ProtocolException(VncErrorCode.PROTOCOL_DECODE_ERROR));
      return;
    }

    byte[] reason = new byte[actualReadableBytes()];
    in.readBytes(reason);
    String error = new String(reason, ASCII);
    ctx.fireExceptionCaught(new ProtocolException(error.trim()));
  }

  protected PixelFormat parsePixelFormat(ByteBuf m) {
    int bpp = m.readUnsignedByte();
    int depth = m.readUnsignedByte();
    boolean bigEndian = m.readUnsignedByte() == 1;
    boolean trueColor = m.readUnsignedByte() == 1;
    int redMax = m.readUnsignedShort();
    int greenMax = m.readUnsignedShort();
    int blueMax = m.readUnsignedShort();
    int redShift = m.readUnsignedByte();
    int greenShift = m.readUnsignedByte();
    int blueShift = m.readUnsignedByte();
    m.skipBytes(3);
    return new PixelFormat(
        bpp,
        depth,
        bigEndian,
        trueColor,
        redMax,
        greenMax,
        blueMax,
        redShift,
        greenShift,
        blueShift);
  }
}
