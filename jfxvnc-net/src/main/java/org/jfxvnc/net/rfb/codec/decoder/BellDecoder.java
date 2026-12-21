package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;

public class BellDecoder implements FrameDecoder {

  public BellDecoder() {}

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!in.isReadable(1)) {
      return false;
    }
    in.skipBytes(1);
    out.add(new BellEvent());
    return true;
  }
}
