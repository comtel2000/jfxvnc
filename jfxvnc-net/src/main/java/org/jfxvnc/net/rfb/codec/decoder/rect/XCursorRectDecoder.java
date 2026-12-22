package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;

/**
 * Decodes the RFB {@code X Cursor} ({@code -240}) pseudo-encoding into a straight ARGB32 {@link
 * CursorImageRect}.
 */
public class XCursorRectDecoder implements FrameRectDecoder {

  private FrameRect rect;

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    int width = rect.width();
    int height = rect.height();
    if (width == 0 || height == 0) {
      out.add(new CursorImageRect(rect.x(), rect.y(), 0, 0, ctx.alloc().buffer(0, 0)));
      return true;
    }

    int rowBytes = (width + 7) / 8;
    int bitmapBytes = rowBytes * height;
    int totalBytes = 6 + (bitmapBytes * 2);
    if (!in.isReadable(totalBytes)) {
      return false;
    }

    int fgR = in.readUnsignedByte();
    int fgG = in.readUnsignedByte();
    int fgB = in.readUnsignedByte();
    int bgR = in.readUnsignedByte();
    int bgG = in.readUnsignedByte();
    int bgB = in.readUnsignedByte();
    int fgArgb = 0xFF000000 | (fgR << 16) | (fgG << 8) | fgB;
    int bgArgb = 0xFF000000 | (bgR << 16) | (bgG << 8) | bgB;

    int imgStart = in.readerIndex();
    int maskStart = imgStart + bitmapBytes;

    int pixelBytes = width * height * 4;
    ByteBuf argb = ctx.alloc().buffer(pixelBytes, pixelBytes);
    for (int y = 0; y < height; y++) {
      int rowOffset = y * rowBytes;
      for (int x = 0; x < width; x++) {
        int byteIdx = rowOffset + (x >> 3);
        int bitMask = 1 << (7 - (x & 7));
        boolean opaque = (in.getUnsignedByte(maskStart + byteIdx) & bitMask) != 0;
        if (!opaque) {
          argb.writeInt(0);
        } else {
          boolean foreground = (in.getUnsignedByte(imgStart + byteIdx) & bitMask) != 0;
          argb.writeInt(foreground ? fgArgb : bgArgb);
        }
      }
    }

    in.skipBytes(bitmapBytes * 2);
    out.add(new CursorImageRect(rect.x(), rect.y(), width, height, argb));
    return true;
  }
}
