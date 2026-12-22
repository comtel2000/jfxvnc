package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;

/** Decodes RFB {@code xvp} server messages (message type {@code 250}). */
class XvpDecoder implements FrameDecoder {

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    if (!in.isReadable(4)) {
      return false;
    }
    in.skipBytes(2); // msgType (250) + padding
    int version = in.readUnsignedByte();
    int code = in.readUnsignedByte();
    out.add(new XvpEvent(version, code));
    return true;
  }
}
