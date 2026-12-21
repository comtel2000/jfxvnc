package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * RFB 3.8 ZRLE (Zlib Run-Length Encoding, type 16) decoder. Decodes persistent-stream
 * zlib-compressed 64x64 tiles (Raw, Solid, Packed Palette, Plain RLE, Palette RLE).
 */
public class ZrleRectDecoder extends RawRectDecoder {

  private static final Logger logger = LoggerFactory.getLogger(ZrleRectDecoder.class);
  private static final int TILE_SIZE = 64;

  private final Inflater inflater = new Inflater();
  private final byte[] inflateChunk = new byte[8192];
  private final ByteArrayOutputStream inflatedStream = new ByteArrayOutputStream(16384);
  private final byte[][] palette = new byte[128][3];
  private final byte[] pixelTmp = new byte[3];

  private final int cpixelBytes;
  private final boolean cpixelMsbAligned;
  private boolean initialized;

  public ZrleRectDecoder(PixelFormat pixelFormat) {
    super(pixelFormat);
    boolean fitsIn3Bytes =
        pixelFormat.trueColor() && pixelFormat.bitPerPixel() == 32 && pixelFormat.depth() <= 24;
    if (fitsIn3Bytes) {
      this.cpixelBytes = 3;
      this.cpixelMsbAligned =
          pixelFormat.redShift() >= 8
              && pixelFormat.greenShift() >= 8
              && pixelFormat.blueShift() >= 8;
    } else {
      this.cpixelBytes = bpp;
      this.cpixelMsbAligned = false;
    }
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!initialized) {
      if (!in.isReadable(4)) {
        return false;
      }
      capacity = (int) in.readUnsignedInt();
      initialized = true;
    }
    if (!in.isReadable(capacity)) {
      return false;
    }
    decodeZrle(ctx, in, out);
    return true;
  }

  private void decodeZrle(ChannelHandlerContext ctx, ByteBuf frame, List<Object> out) {
    initialized = false;
    if (frame.hasArray()) {
      inflater.setInput(frame.array(), frame.arrayOffset() + frame.readerIndex(), capacity);
      frame.skipBytes(capacity);
    } else {
      byte[] compressed = new byte[capacity];
      frame.readBytes(compressed);
      inflater.setInput(compressed);
    }

    inflatedStream.reset();
    try {
      while (!inflater.needsInput()) {
        int n = inflater.inflate(inflateChunk);
        if (n == 0) {
          break;
        }
        inflatedStream.write(inflateChunk, 0, n);
      }
    } catch (DataFormatException e) {
      logger.error("ZRLE inflate failed: {}", e.getMessage(), e);
      return;
    }

    byte[] data = inflatedStream.toByteArray();
    int[] pos = {0};

    int rectW = rect.width();
    int rectH = rect.height();
    int outBpp = bpp == 1 ? 1 : 3;
    int totalBytes = rectW * rectH * outBpp;
    ByteBuf pixels = ctx.alloc().buffer(totalBytes, totalBytes);
    pixels.writerIndex(pixels.readerIndex() + totalBytes);
    int baseIdx = pixels.readerIndex();

    for (int ty = 0; ty < rectH; ty += TILE_SIZE) {
      int th = Math.min(TILE_SIZE, rectH - ty);
      for (int tx = 0; tx < rectW; tx += TILE_SIZE) {
        int tw = Math.min(TILE_SIZE, rectW - tx);
        if (pos[0] >= data.length) {
          logger.error("ZRLE stream truncated at tile ({},{})", tx, ty);
          pixels.release();
          return;
        }
        int subencoding = data[pos[0]++] & 0xFF;
        decodeTile(data, pos, pixels, baseIdx, rectW, tx, ty, tw, th, outBpp, subencoding);
      }
    }

    out.add(new RawImageRect(rect.x(), rect.y(), rectW, rectH, pixels, rectW * outBpp));
  }

  private void decodeTile(
      byte[] data,
      int[] pos,
      ByteBuf pixels,
      int baseIdx,
      int rectW,
      int tx,
      int ty,
      int tw,
      int th,
      int outBpp,
      int subencoding) {
    if (subencoding == 0) {
      // Raw tile
      for (int y = 0; y < th; y++) {
        int rowOffset = baseIdx + ((ty + y) * rectW + tx) * outBpp;
        for (int x = 0; x < tw; x++) {
          readCpixel(data, pos, pixelTmp);
          writeOutPixel(pixels, rowOffset + (x * outBpp), outBpp, pixelTmp);
        }
      }
    } else if (subencoding == 1) {
      // Solid tile
      readCpixel(data, pos, pixelTmp);
      for (int y = 0; y < th; y++) {
        int rowOffset = baseIdx + ((ty + y) * rectW + tx) * outBpp;
        for (int x = 0; x < tw; x++) {
          writeOutPixel(pixels, rowOffset + (x * outBpp), outBpp, pixelTmp);
        }
      }
    } else if (subencoding >= 2 && subencoding <= 16) {
      // Packed palette
      int paletteSize = subencoding;
      for (int i = 0; i < paletteSize; i++) {
        readCpixel(data, pos, palette[i]);
      }
      int bitsPerPixel = paletteSize == 2 ? 1 : (paletteSize <= 4 ? 2 : 4);
      int mask = (1 << bitsPerPixel) - 1;
      for (int y = 0; y < th; y++) {
        int rowOffset = baseIdx + ((ty + y) * rectW + tx) * outBpp;
        int bitBuf = 0;
        int bitsLeft = 0;
        for (int x = 0; x < tw; x++) {
          if (bitsLeft == 0) {
            bitBuf = data[pos[0]++] & 0xFF;
            bitsLeft = 8;
          }
          bitsLeft -= bitsPerPixel;
          int idx = (bitBuf >>> bitsLeft) & mask;
          writeOutPixel(pixels, rowOffset + (x * outBpp), outBpp, palette[idx]);
        }
      }
    } else if (subencoding == 128) {
      // Plain RLE
      int total = tw * th;
      int written = 0;
      while (written < total) {
        readCpixel(data, pos, pixelTmp);
        int runLen = readRunLength(data, pos);
        for (int r = 0; r < runLen && written < total; r++, written++) {
          int x = written % tw;
          int y = written / tw;
          int dst = baseIdx + ((ty + y) * rectW + (tx + x)) * outBpp;
          writeOutPixel(pixels, dst, outBpp, pixelTmp);
        }
      }
    } else if (subencoding >= 130) {
      // Palette RLE
      int paletteSize = subencoding - 128;
      for (int i = 0; i < paletteSize; i++) {
        readCpixel(data, pos, palette[i]);
      }
      int total = tw * th;
      int written = 0;
      while (written < total) {
        int b = data[pos[0]++] & 0xFF;
        int idx = b & 0x7F;
        int runLen = (b & 0x80) != 0 ? readRunLength(data, pos) : 1;
        byte[] color = palette[idx];
        for (int r = 0; r < runLen && written < total; r++, written++) {
          int x = written % tw;
          int y = written / tw;
          int dst = baseIdx + ((ty + y) * rectW + (tx + x)) * outBpp;
          writeOutPixel(pixels, dst, outBpp, color);
        }
      }
    } else {
      logger.warn("unsupported ZRLE subencoding: {}", subencoding);
    }
  }

  private static int readRunLength(byte[] data, int[] pos) {
    int len = 1;
    int b;
    do {
      b = data[pos[0]++] & 0xFF;
      len += b;
    } while (b == 255);
    return len;
  }

  private void readCpixel(byte[] data, int[] pos, byte[] dst) {
    int p = pos[0];
    if (cpixelBytes == 1) {
      dst[0] = data[p];
      pos[0] = p + 1;
    } else if (cpixelBytes == 2) {
      int v =
          bigEndian
              ? (((data[p] & 0xFF) << 8) | (data[p + 1] & 0xFF))
              : ((data[p] & 0xFF) | ((data[p + 1] & 0xFF) << 8));
      decodePixel16ToRgb(v, dst);
      pos[0] = p + 2;
    } else if (cpixelBytes == 3) {
      byte c0 = data[p];
      byte c1 = data[p + 1];
      byte c2 = data[p + 2];
      pos[0] = p + 3;
      if (bigEndian) {
        dst[0] = c0;
        dst[1] = c1;
        dst[2] = c2;
      } else {
        dst[0] = c2;
        dst[1] = c1;
        dst[2] = c0;
      }
    } else {
      byte c0 = data[p];
      byte c1 = data[p + 1];
      byte c2 = data[p + 2];
      pos[0] = p + 4;
      dst[0] = bigEndian ? c0 : c2;
      dst[1] = c1;
      dst[2] = bigEndian ? c2 : c0;
    }
  }

  private static void writeOutPixel(ByteBuf pixels, int dstIdx, int outBpp, byte[] color) {
    if (outBpp == 1) {
      pixels.setByte(dstIdx, color[0]);
    } else {
      pixels.setByte(dstIdx, color[0]);
      pixels.setByte(dstIdx + 1, color[1]);
      pixels.setByte(dstIdx + 2, color[2]);
    }
  }

  @Override
  public void close() {
    inflater.end();
  }
}
