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
    int width = rect.width();
    int height = rect.height();
    int pixelCount = width * height;
    if (pixelCount == 0) {
      out.add(new CursorImageRect(rect.x(), rect.y(), 0, 0, ctx.alloc().buffer(0, 0)));
      return;
    }

    int outBytes = pixelCount * 4;
    ByteBuf pixels = ctx.alloc().buffer(outBytes, outBytes);

    if (bpp == 4) {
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
        pixels.writeInt((r << rShift) | (c1 << gShift) | (b << bShift) | 0xFF000000);
      }
    } else if (bpp == 2) {
      for (int i = 0; i < pixelCount; i++) {
        int v = bigEndian ? frame.readUnsignedShort() : frame.readUnsignedShortLE();
        int r = (((v >> redShift) & redMax) * 255) / redMax;
        int g = (((v >> greenShift) & greenMax) * 255) / greenMax;
        int b = (((v >> blueShift) & blueMax) * 255) / blueMax;
        pixels.writeInt(0xFF000000 | (r << 16) | (g << 8) | b);
      }
    } else {
      for (int i = 0; i < pixelCount; i++) {
        int v = frame.readUnsignedByte();
        pixels.writeInt(0xFF000000 | (v << 16) | (v << 8) | v);
      }
    }

    if (bitMaskLength > 0) {
      int maskBytesPerRow = (width + 7) >> 3;
      int maskStart = frame.readerIndex();
      for (int y = 0; y < height; y++) {
        int rowMaskOffset = maskStart + (y * maskBytesPerRow);
        int rowPixelOffset = y * width;
        for (int x = 0; x < width; x++) {
          if ((frame.getByte(rowMaskOffset + (x >> 3)) & (1 << (7 - (x & 7)))) == 0) {
            int offset = (rowPixelOffset + x) << 2;
            int rgb = pixels.getInt(offset) & 0x00FFFFFF;
            // Windows monochrome XOR cursors (resize arrows, I-beam) encode inverted pixels
            // with mask=0 and RGB=0xFFFFFF. Preserve them as opaque dark pixels instead of
            // transparent so the cursor remains visible, while keeping other mask=0 pixels
            // transparent.
            pixels.setInt(offset, rgb == 0x00FFFFFF ? 0xFF000000 : 0);
          }
        }
      }
      frame.skipBytes(bitMaskLength);
    }
    out.add(new CursorImageRect(rect.x(), rect.y(), width, height, pixels));
  }
}
