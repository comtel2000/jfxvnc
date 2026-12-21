package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;

public class RawRectDecoder implements FrameRectDecoder {

  protected final boolean bigEndian;
  protected final int bpp;
  protected int capacity;
  protected FrameRect rect;
  protected PixelFormat pixelFormat;

  protected final int redPos;
  protected final int bluePos;

  protected final int redShift;
  protected final int greenShift;
  protected final int blueShift;
  protected final int redMax;
  protected final int greenMax;
  protected final int blueMax;

  public RawRectDecoder(PixelFormat pixelFormat) {
    this.pixelFormat = pixelFormat;
    this.bigEndian = pixelFormat.bigEndian();
    this.redPos = bigEndian ? 0 : 2;
    this.bluePos = bigEndian ? 2 : 0;
    this.bpp = pixelFormat.bytePerPixel();
    this.redShift = pixelFormat.redShift();
    this.greenShift = pixelFormat.greenShift();
    this.blueShift = pixelFormat.blueShift();
    this.redMax = Math.max(1, pixelFormat.redMax());
    this.greenMax = Math.max(1, pixelFormat.greenMax());
    this.blueMax = Math.max(1, pixelFormat.blueMax());
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!in.isReadable(capacity)) {
      return false;
    }

    sendRect(ctx, in, out);
    return true;
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
    this.capacity = rect.width() * rect.height() * bpp;
  }

  protected void sendRect(ChannelHandlerContext ctx, ByteBuf frame, List<Object> out) {
    if (bpp == 1) {
      ByteBuf pixels = frame.readRetainedSlice(capacity);
      out.add(
          new RawImageRect(rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width()));
      return;
    }

    if (bpp == 2) {
      int pixelCount = capacity / 2;
      int size = pixelCount * 3;
      ByteBuf pixels = ctx.alloc().buffer(size, size);
      for (int i = 0; i < pixelCount; i++) {
        int v = bigEndian ? frame.readUnsignedShort() : frame.readUnsignedShortLE();
        writePixel16AsRgb(v, pixels);
      }
      out.add(
          new RawImageRect(
              rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width() * 3));
      return;
    }

    // reduce 4 byte to 3 byte RGB
    int pixelCount = capacity / 4;
    int size = pixelCount * 3;
    ByteBuf pixels = ctx.alloc().buffer(size, size);
    if (bigEndian) {
      for (int i = 0; i < pixelCount; i++) {
        pixels.writeMedium(frame.readInt() >>> 8);
      }
    } else {
      for (int i = 0; i < pixelCount; i++) {
        pixels.writeMedium(frame.readIntLE());
      }
    }
    out.add(
        new RawImageRect(
            rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width() * 3));
  }

  protected final void writePixel16AsRgb(int pixel16, ByteBuf out) {
    int r = (((pixel16 >> redShift) & redMax) * 255) / redMax;
    int g = (((pixel16 >> greenShift) & greenMax) * 255) / greenMax;
    int b = (((pixel16 >> blueShift) & blueMax) * 255) / blueMax;
    out.writeByte(r).writeByte(g).writeByte(b);
  }

  protected final void decodePixel16ToRgb(int pixel16, byte[] rgbOut) {
    rgbOut[0] = (byte) ((((pixel16 >> redShift) & redMax) * 255) / redMax);
    rgbOut[1] = (byte) ((((pixel16 >> greenShift) & greenMax) * 255) / greenMax);
    rgbOut[2] = (byte) ((((pixel16 >> blueShift) & blueMax) * 255) / blueMax);
  }
}
