package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;

/** Decodes RFB {@code EndOfContinuousUpdates} (message type {@code 150}). */
public class EndOfContinuousUpdatesDecoder implements FrameDecoder {

  public static final Object CONTINUOUS_UPDATES_SUPPORTED = new Object();

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    if (!in.isReadable(1)) {
      return false;
    }
    in.skipBytes(1);
    ctx.fireUserEventTriggered(CONTINUOUS_UPDATES_SUPPORTED);
    return true;
  }
}
