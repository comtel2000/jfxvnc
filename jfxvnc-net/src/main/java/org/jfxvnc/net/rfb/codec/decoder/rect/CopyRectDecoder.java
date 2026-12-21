package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.render.rect.CopyImageRect;

public class CopyRectDecoder implements FrameRectDecoder {

  private FrameRect rect;

  public CopyRectDecoder(PixelFormat pixelFormat) {}

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {

    if (!in.isReadable(4)) {
      return false;
    }
    int sryX = in.readShort();
    int srcY = in.readShort();

    out.add(new CopyImageRect(rect.x(), rect.y(), rect.width(), rect.height(), sryX, srcY));
    return true;
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }
}
