package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;

/** RFB RRE (Rise-and-Run-length Encoding, type 2) decoder. */
public class RreRectDecoder extends RawRectDecoder {

  private boolean headerRead;
  private int numSubrects;
  private int subrectsRemaining;
  private final byte[] color = new byte[3];
  private ByteBuf pixels;
  private int outBpp;

  public RreRectDecoder(PixelFormat pixelFormat) {
    super(pixelFormat);
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!headerRead) {
      if (!in.isReadable(4 + bpp)) {
        return false;
      }
      numSubrects = (int) in.readUnsignedInt();
      subrectsRemaining = numSubrects;
      readPixel(in, color);

      outBpp = bpp == 1 ? 1 : 3;
      int pixelCount = rect.width() * rect.height();
      int size = pixelCount * outBpp;
      pixels = ctx.alloc().buffer(size, size);
      if (outBpp == 1) {
        byte c0 = color[0];
        for (int i = 0; i < pixelCount; i++) {
          pixels.writeByte(c0);
        }
      } else {
        byte r = color[0], g = color[1], b = color[2];
        for (int i = 0; i < pixelCount; i++) {
          pixels.writeByte(r).writeByte(g).writeByte(b);
        }
      }
      headerRead = true;
    }

    int subrectBytes = bpp + 8;
    int rectW = rect.width();
    int rectH = rect.height();
    int baseIndex = pixels.readerIndex();

    while (subrectsRemaining > 0) {
      if (!in.isReadable(subrectBytes)) {
        return false;
      }
      readPixel(in, color);
      int sx = in.readUnsignedShort();
      int sy = in.readUnsignedShort();
      int sw = in.readUnsignedShort();
      int sh = in.readUnsignedShort();

      int xEnd = Math.min(rectW, sx + sw);
      int yEnd = Math.min(rectH, sy + sh);
      if (outBpp == 1) {
        byte c0 = color[0];
        for (int y = sy; y < yEnd; y++) {
          int rowStart = baseIndex + (y * rectW);
          for (int x = sx; x < xEnd; x++) {
            pixels.setByte(rowStart + x, c0);
          }
        }
      } else {
        byte r = color[0], g = color[1], b = color[2];
        for (int y = sy; y < yEnd; y++) {
          int rowStart = baseIndex + (y * rectW * 3);
          for (int x = sx; x < xEnd; x++) {
            int idx = rowStart + (x * 3);
            pixels.setByte(idx, r);
            pixels.setByte(idx + 1, g);
            pixels.setByte(idx + 2, b);
          }
        }
      }
      subrectsRemaining--;
    }

    ByteBuf completed = pixels;
    pixels = null;
    headerRead = false;
    out.add(new RawImageRect(rect.x(), rect.y(), rectW, rectH, completed, rectW * outBpp));
    return true;
  }

  private void readPixel(ByteBuf in, byte[] dst) {
    if (bpp == 1) {
      dst[0] = in.readByte();
    } else if (bpp == 2) {
      int v = bigEndian ? in.readUnsignedShort() : in.readUnsignedShortLE();
      decodePixel16ToRgb(v, dst);
    } else {
      byte c0 = in.readByte();
      byte c1 = in.readByte();
      byte c2 = in.readByte();
      in.skipBytes(1);
      dst[0] = bigEndian ? c0 : c2;
      dst[1] = c1;
      dst[2] = bigEndian ? c2 : c0;
    }
  }

  @Override
  public void close() {
    if (pixels != null && pixels.refCnt() > 0) {
      pixels.release();
      pixels = null;
    }
    headerRead = false;
  }
}
