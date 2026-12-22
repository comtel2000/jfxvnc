package org.jfxvnc.net.rfb.codec.handshaker;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ReplayingDecoder;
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

/**
 * Decoder for RFB 3.7 handshakes: like 3.8 it reads a list of security types, but {@link
 * SecurityType#NONE} skips {@code SecurityResult} and failed {@code SecurityResult} carries no
 * reason string.
 */
class RfbClient37Decoder extends ReplayingDecoder<RfbClient37Decoder.State>
    implements RfbClientDecoder {

  private static final Logger logger = LoggerFactory.getLogger(RfbClient37Decoder.class);

  enum State {
    SEC_TYPES,
    SEC_RESULT,
    SERVER_INIT
  }

  public RfbClient37Decoder() {
    super(State.SEC_TYPES);
  }

  @Override
  public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
    if (evt == SecurityType.NONE) {
      checkpoint(State.SERVER_INIT);
    }
    super.userEventTriggered(ctx, evt);
  }

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    switch (state()) {
      case SEC_TYPES -> {
        int count = in.readUnsignedByte();
        if (count == 0) {
          decodeErrorMessage(ctx, in);
          return;
        }
        SecurityType[] serverSecTypes = new SecurityType[count];
        for (int i = 0; i < count; i++) {
          int sec = in.readUnsignedByte();
          serverSecTypes[i] = SecurityType.valueOf(sec);
          if (serverSecTypes[i] == SecurityType.UNKNOWN) {
            logger.error("unsupported security type: {}", sec);
          }
        }
        logger.debug("RFB 3.7 supported security types: {}", Arrays.toString(serverSecTypes));
        checkpoint(State.SEC_RESULT);
        out.add(new SecurityTypesEvent(true, serverSecTypes));
      }
      case SEC_RESULT -> {
        int secResult = in.readInt();
        logger.debug("RFB 3.7 server login {}", secResult == 0 ? "succeed" : "failed");
        if (secResult != 0) {
          out.add(new SecurityResultEvent(false, new SecurityException(VncErrorCode.AUTH_FAILED)));
          return;
        }
        out.add(new SecurityResultEvent(true));
        checkpoint(State.SERVER_INIT);
      }
      case SERVER_INIT -> {
        int fbWidth = in.readUnsignedShort();
        int fbHeight = in.readUnsignedShort();
        PixelFormat pf = parsePixelFormat(in);
        byte[] name = new byte[in.readInt()];
        in.readBytes(name);
        out.add(
            new ServerInitEvent(
                fbWidth, fbHeight, pf, new String(name, StandardCharsets.US_ASCII)));
      }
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
    ctx.fireExceptionCaught(new ProtocolException(new String(text, StandardCharsets.US_ASCII)));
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
