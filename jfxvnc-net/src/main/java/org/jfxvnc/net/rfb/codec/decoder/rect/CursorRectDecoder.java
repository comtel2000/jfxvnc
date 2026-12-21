package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;

public class CursorRectDecoder extends RawRectDecoder {

  private int bitMaskLength;

  public CursorRectDecoder(PixelFormat pixelFormat) {
    super(pixelFormat);
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
    this.bitMaskLength = Math.floorDiv(rect.width() + 7, 8) * rect.height();
    this.capacity = (rect.width() * rect.height() * bpp) + bitMaskLength;
  }

  @Override
  protected void sendRect(ChannelHandlerContext ctx, ByteBuf frame, List<Object> out) {
    int pixelBytes = capacity - bitMaskLength;
    ByteBuf pixels = ctx.alloc().buffer(pixelBytes, pixelBytes);
    int pixelCount = pixelBytes / 4;
    int rShift = pixelFormat.redShift();
    int gShift = pixelFormat.greenShift();
    int bShift = pixelFormat.blueShift();

    for (int i = 0; i < pixelCount; i++) {
      int c0 = frame.readUnsignedByte();
      int c1 = frame.readUnsignedByte();
      int c2 = frame.readUnsignedByte();
      frame.skipBytes(1);
      int r = bigEndian ? c0 : c2;
      int b = bigEndian ? c2 : c0;
      pixels.writeInt((r << rShift) | (c1 << gShift) | (b << bShift) | 0xff000000);
    }

    if (bitMaskLength > 0) {
      int width = rect.width();
      int height = rect.height();
      int maskBytesPerRow = (width + 7) >> 3;
      int maskStart = frame.readerIndex();
      for (int y = 0; y < height; y++) {
        int rowMaskOffset = maskStart + (y * maskBytesPerRow);
        int rowPixelOffset = y * width;
        for (int x = 0; x < width; x++) {
          if ((frame.getByte(rowMaskOffset + (x >> 3)) & (1 << (7 - (x & 7)))) == 0) {
            pixels.setInt((rowPixelOffset + x) << 2, 0);
          }
        }
      }
      frame.skipBytes(bitMaskLength);
    }
    out.add(new CursorImageRect(rect.x(), rect.y(), rect.width(), rect.height(), pixels));
  }
}
