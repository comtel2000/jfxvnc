package org.jfxvnc.net.rfb.codec.handshaker;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ReplayingDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityResultEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityTypesEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.ServerInitEvent;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.SecurityException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class RfbClient38Decoder extends ReplayingDecoder<RfbClient38Decoder.State>
    implements RfbClientDecoder {

  private static Logger logger = LoggerFactory.getLogger(RfbClient38Decoder.class);

  protected final Charset ASCII = StandardCharsets.US_ASCII;

  private boolean tightSecurity;

  public RfbClient38Decoder() {
    super(State.SEC_TYPES);
  }

  enum State {
    SEC_TYPES,
    SEC_AUTH,
    SEC_RESULT,
    SERVER_INIT
  }

  @Override
  public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
    if (evt == SecurityType.Tight) {
      this.tightSecurity = true;
    }
    super.userEventTriggered(ctx, evt);
  }

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    switch (state()) {
      case SEC_TYPES:
        int numberOfSecurtiyTypes = in.readUnsignedByte();
        if (numberOfSecurtiyTypes == 0) {
          logger.error("no security types available");
          decodeErrorMessage(ctx, in);
          return;
        }
        SecurityType[] serverSecTypes = new SecurityType[numberOfSecurtiyTypes];
        for (int i = 0; i < numberOfSecurtiyTypes; i++) {
          int sec = in.readUnsignedByte();
          serverSecTypes[i] = SecurityType.valueOf(sec);
          if (serverSecTypes[i] == SecurityType.UNKNOWN) {
            logger.error("un supported security types: {}", sec);
          }
        }
        logger.debug("supported security types: {}", Arrays.toString(serverSecTypes));
        checkpoint(State.SEC_RESULT);
        out.add(new SecurityTypesEvent(true, serverSecTypes));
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
        if (tightSecurity) {
          int numServerMsgs = in.readUnsignedShort();
          int numClientMsgs = in.readUnsignedShort();
          int numEncodings = in.readUnsignedShort();
          in.skipBytes(2); // padding
          int capCount = numServerMsgs + numClientMsgs + numEncodings;
          if (capCount > 0) {
            in.skipBytes(capCount * 16);
          }
          logger.debug(
              "Tight ServerInit capabilities consumed (srv={}, cli={}, enc={})",
              numServerMsgs,
              numClientMsgs,
              numEncodings);
        }
        out.add(new ServerInitEvent(fbWidth, fbHeight, pf, new String(name, ASCII)));
        break;
      default:
        break;
    }
  }

  private void decodeErrorMessage(ChannelHandlerContext ctx, ByteBuf in) {

    int length = in.readInt();
    if (length == 0) {
      ctx.fireExceptionCaught(new ProtocolException(VncErrorCode.PROTOCOL_DECODE_ERROR));
      return;
    }
    byte[] text = new byte[length];
    in.readBytes(text);
    ctx.fireExceptionCaught(new ProtocolException(new String(text, ASCII)));
  }

  private PixelFormat parsePixelFormat(ByteBuf m) {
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
