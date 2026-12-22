package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.encoder.FenceEvent;

/** Decodes RFB {@code Fence} (message type {@code 248}) and echoes responses when requested. */
class FenceDecoder implements FrameDecoder {

  static final int FLAG_REQUEST = 1 << 31;

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    if (!in.isReadable(9)) {
      return false;
    }
    in.markReaderIndex();
    in.skipBytes(4); // msgType (248) + 3 padding
    int flags = in.readInt();
    int len = in.readUnsignedByte();
    if (!in.isReadable(len)) {
      in.resetReaderIndex();
      return false;
    }
    byte[] payload = new byte[len];
    if (len > 0) {
      in.readBytes(payload);
    }
    if ((flags & FLAG_REQUEST) != 0) {
      ctx.channel()
          .writeAndFlush(new FenceEvent(flags & ~FLAG_REQUEST, payload), ctx.voidPromise());
    }
    return true;
  }
}
