package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.ArrayList;
import java.util.List;
import org.jfxvnc.net.rfb.codec.decoder.ExtendedDesktopSizeEvent;
import org.jfxvnc.net.rfb.codec.decoder.ExtendedDesktopSizeEvent.ScreenInfo;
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
    in.skipBytes(4); // numScreens + 3 padding bytes
    List<ScreenInfo> screens = new ArrayList<>(numScreens);
    for (int i = 0; i < numScreens; i++) {
      int id = in.readInt();
      int x = in.readUnsignedShort();
      int y = in.readUnsignedShort();
      int w = in.readUnsignedShort();
      int h = in.readUnsignedShort();
      int flags = in.readInt();
      screens.add(new ScreenInfo(id, x, y, w, h, flags));
    }
    if (rect.y() == ExtendedDesktopSizeEvent.STATUS_NO_ERROR) {
      out.add(new DesktopSizeRect(0, 0, rect.width(), rect.height()));
    }
    out.add(new ExtendedDesktopSizeEvent(rect.x(), rect.y(), rect.width(), rect.height(), screens));
    return true;
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }
}
