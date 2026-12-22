package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jfxvnc.net.rfb.codec.ExtendedClipboard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class ServerCutTextDecoder implements FrameDecoder {

  private static final Logger logger = LoggerFactory.getLogger(ServerCutTextDecoder.class);

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {

    if (!in.isReadable(8)) {
      return false;
    }

    in.markReaderIndex();

    in.skipBytes(4);
    int length = in.readInt();

    if (length < 0) {
      return decodeExtended(ctx, in, -length, out);
    }

    if (!in.isReadable(length)) {
      in.resetReaderIndex();
      return false;
    }

    byte[] text = new byte[length];
    in.readBytes(text);
    out.add(new ServerCutTextEvent(new String(text, StandardCharsets.ISO_8859_1)));
    return true;
  }

  private boolean decodeExtended(
      ChannelHandlerContext ctx, ByteBuf in, int payloadLength, List<Object> out) throws Exception {
    if (payloadLength < 4 || !in.isReadable(payloadLength)) {
      in.resetReaderIndex();
      return false;
    }

    int flags = in.readInt();
    int dataLen = payloadLength - 4;
    byte[] data = new byte[dataLen];
    if (dataLen > 0) {
      in.readBytes(data);
    }

    if ((flags & ExtendedClipboard.ACTION_CAPS) != 0) {
      logger.debug("extended clipboard CAPS received (flags=0x{})", Integer.toHexString(flags));
      ByteBuf caps = ctx.alloc().buffer(16, 16);
      ExtendedClipboard.writeCaps(caps);
      ctx.writeAndFlush(caps, ctx.voidPromise());
      ctx.fireUserEventTriggered(ExtendedClipboard.CAPS_NEGOTIATED);
      return true;
    }

    if ((flags & ExtendedClipboard.ACTION_NOTIFY) != 0
        && (flags & ExtendedClipboard.FORMAT_TEXT) != 0) {
      ByteBuf req = ctx.alloc().buffer(12, 12);
      ExtendedClipboard.writeRequest(req, ExtendedClipboard.FORMAT_TEXT);
      ctx.writeAndFlush(req, ctx.voidPromise());
      return true;
    }

    if ((flags & ExtendedClipboard.ACTION_PROVIDE) != 0
        && (flags & ExtendedClipboard.FORMAT_TEXT) != 0
        && dataLen > 0) {
      String text = ExtendedClipboard.decodeProvideText(data);
      out.add(new ServerCutTextEvent(text));
      return true;
    }

    if ((flags & ExtendedClipboard.ACTION_REQUEST) != 0
        || (flags & ExtendedClipboard.ACTION_PEEK) != 0) {
      boolean isPeek = (flags & ExtendedClipboard.ACTION_PEEK) != 0;
      int formats = flags & 0x00FFFFFF;
      out.add(new ExtendedClipboardRequestEvent(flags, formats, isPeek));
      return true;
    }
    return true;
  }
}
