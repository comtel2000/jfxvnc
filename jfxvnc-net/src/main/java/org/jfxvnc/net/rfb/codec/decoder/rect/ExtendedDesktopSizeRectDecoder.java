package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;

/** Decodes RFB ExtendedDesktopSize ({@code -308}) pseudo-encoding rectangles. */
public class ExtendedDesktopSizeRectDecoder implements FrameRectDecoder {

  private FrameRect rect;

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    if (!in.isReadable(4)) {
      return false;
    }
    int numScreens = in.getUnsignedByte(in.readerIndex());
    int totalBytes = 4 + (numScreens * 16);
    if (!in.isReadable(totalBytes)) {
      return false;
    }
    in.skipBytes(totalBytes);
    out.add(new DesktopSizeRect(0, 0, rect.width(), rect.height()));
    return true;
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }
}
