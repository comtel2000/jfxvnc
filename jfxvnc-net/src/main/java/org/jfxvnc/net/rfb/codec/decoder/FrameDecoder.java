package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;

public interface FrameDecoder extends AutoCloseable {

  boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception;

  @Override
  default void close() {}
}
