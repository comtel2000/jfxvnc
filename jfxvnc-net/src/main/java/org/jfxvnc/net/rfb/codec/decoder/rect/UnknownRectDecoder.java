package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.PixelFormat;

public class UnknownRectDecoder implements FrameRectDecoder {

  protected final int bpp;
  protected int capacity;

  public UnknownRectDecoder(PixelFormat pixelFormat) {
    this.bpp = pixelFormat.bytePerPixel();
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!in.isReadable(capacity)) {
      return false;
    }
    in.skipBytes(capacity);
    return true;
  }

  @Override
  public void setRect(FrameRect rect) {
    this.capacity = rect.width() * rect.height() * bpp;
  }
}
