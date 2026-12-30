package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;

/**
 * RFB Tight ({@code 7}) rectangle decoder supporting all TightVNC sub-encodings:
 *
 * <ul>
 *   <li>{@code FILL} (solid color)
 *   <li>{@code JPEG} (pluggable via {@link JpegDecoderProvider}, e.g. optional {@code
 *       jfxvnc-turbojpeg} native {@code libjpeg-turbo}, falling back to {@link ImageIoJpegDecoder})
 *   <li>{@code BASIC} with 4 persistent zlib streams and {@code COPY}, {@code PALETTE} (1-bit &amp;
 *       8-bit), and {@code GRADIENT} filters
 * </ul>
 */
public class TightRectDecoder extends RawRectDecoder {

  private static final int FILL_COMPRESSION = 0x08;
  private static final int JPEG_COMPRESSION = 0x09;

  private static final int FILTER_COPY = 0;
  private static final int FILTER_PALETTE = 1;
  private static final int FILTER_GRADIENT = 2;
  private static final int MAX_RECT_PIXELS = 16 * 1024 * 1024;

  private final boolean tight24Bit;
  private final int tpixelSize;
  private final Inflater[] inflaters = new Inflater[4];
  private final JpegDecoder jpegDecoder;

  // Reusable scratch buffers to avoid per-tile heap allocations on the hot path
  private byte[] compressedBuf = new byte[4096];
  private byte[] inflateBuf = new byte[16384];
  private final byte[] paletteBuf = new byte[256 * 3];
  private byte[] outBuf = new byte[16384];
  private int[] gradPrevRow = new int[0];
  private int[] gradCurrRow = new int[0];

  public TightRectDecoder(PixelFormat pixelFormat) {
    this(pixelFormat, JpegDecoderProvider.resolveDefault());
  }

  public TightRectDecoder(PixelFormat pixelFormat, JpegDecoder jpegDecoder) {
    super(pixelFormat);
    this.jpegDecoder = Objects.requireNonNull(jpegDecoder, "jpegDecoder must not be null");
    this.tight24Bit =
        pixelFormat.trueColor()
            && pixelFormat.bitPerPixel() == 32
            && pixelFormat.depth() == 24
            && pixelFormat.redMax() == 255
            && pixelFormat.greenMax() == 255
            && pixelFormat.blueMax() == 255;
    this.tpixelSize = tight24Bit ? 3 : bpp;
    for (int i = 0; i < inflaters.length; i++) {
      inflaters[i] = new Inflater();
    }
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!in.isReadable()) {
      return false;
    }

    int pixelCount = checkedPixelCount();
    in.markReaderIndex();
    int ctrl = in.readUnsignedByte();
    int subEncoding = (ctrl >> 4) & 0x0F;

    if (subEncoding == FILL_COMPRESSION) {
      if (!in.isReadable(tpixelSize)) {
        in.resetReaderIndex();
        return false;
      }
      resetRequestedStreams(ctrl);
      decodeFill(ctx, in, out);
      return true;
    }

    if (subEncoding == JPEG_COMPRESSION) {
      int jpegLen = readCompactLength(in);
      if (jpegLen < 0 || !in.isReadable(jpegLen)) {
        in.resetReaderIndex();
        return false;
      }
      resetRequestedStreams(ctrl);
      byte[] buf = ensureCompressedBuf(jpegLen);
      in.readBytes(buf, 0, jpegLen);
      decodeJpeg(ctx, buf, jpegLen, out);
      return true;
    }

    if (subEncoding > 0x07) {
      throw new ProtocolException(
          VncErrorCode.PROTOCOL_DECODE_ERROR,
          "Unsupported Tight sub-encoding: 0x" + Integer.toHexString(subEncoding));
    }

    int streamId = (ctrl >> 4) & 0x03;
    boolean readFilterId = (ctrl & 0x40) != 0;
    int filterId = FILTER_COPY;
    if (readFilterId) {
      if (!in.isReadable()) {
        in.resetReaderIndex();
        return false;
      }
      filterId = in.readUnsignedByte();
    }

    int width = rect.width();
    int height = rect.height();
    int paletteSize = 0;

    int uncompressedSize;
    if (filterId == FILTER_PALETTE) {
      if (!in.isReadable()) {
        in.resetReaderIndex();
        return false;
      }
      paletteSize = in.readUnsignedByte() + 1;
      int paletteWireBytes = paletteSize * tpixelSize;
      if (!in.isReadable(paletteWireBytes)) {
        in.resetReaderIndex();
        return false;
      }
      readPalette(in, paletteSize, paletteBuf);
      uncompressedSize = paletteSize <= 2 ? ((width + 7) / 8) * height : pixelCount;
    } else if (filterId == FILTER_COPY || filterId == FILTER_GRADIENT) {
      uncompressedSize = pixelCount * tpixelSize;
    } else {
      throw new ProtocolException(
          VncErrorCode.PROTOCOL_DECODE_ERROR, "Unsupported Tight filter: " + filterId);
    }

    byte[] data;
    if (uncompressedSize < 12) {
      if (!in.isReadable(uncompressedSize)) {
        in.resetReaderIndex();
        return false;
      }
      resetRequestedStreams(ctrl);
      data = ensureInflateBuf(uncompressedSize);
      in.readBytes(data, 0, uncompressedSize);
    } else {
      int compressedLen = readCompactLength(in);
      if (compressedLen < 0 || !in.isReadable(compressedLen)) {
        in.resetReaderIndex();
        return false;
      }
      resetRequestedStreams(ctrl);
      data = ensureInflateBuf(uncompressedSize);
      byte[] compressed = ensureCompressedBuf(compressedLen);
      in.readBytes(compressed, 0, compressedLen);
      inflate(inflaters[streamId], compressed, compressedLen, data, uncompressedSize);
    }

    emitBasicRect(ctx, filterId, paletteSize, paletteBuf, data, out);
    return true;
  }

  private void resetRequestedStreams(int ctrl) {
    for (int i = 0; i < 4; i++) {
      if ((ctrl & (1 << i)) != 0) {
        inflaters[i].reset();
      }
    }
  }

  private int checkedPixelCount() throws ProtocolException {
    int width = rect.width();
    int height = rect.height();
    long pixelCount = (long) width * height;
    if (width <= 0 || height <= 0 || pixelCount > MAX_RECT_PIXELS) {
      throw new ProtocolException(
          VncErrorCode.PROTOCOL_DECODE_ERROR,
          "Invalid Tight rectangle dimensions: " + width + "x" + height);
    }
    return (int) pixelCount;
  }

  private void decodeFill(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    int pixelCount = rect.width() * rect.height();
    if (bpp == 1) {
      byte idx = in.readByte();
      byte[] dst = ensureOutBuf(pixelCount);
      java.util.Arrays.fill(dst, 0, pixelCount, idx);
      ByteBuf pixels = ctx.alloc().buffer(pixelCount, pixelCount);
      pixels.writeBytes(dst, 0, pixelCount);
      out.add(
          new RawImageRect(rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width()));
      return;
    }
    int rgb24 = readTpixelAsRgb24(in);
    byte r = (byte) ((rgb24 >> 16) & 0xFF);
    byte g = (byte) ((rgb24 >> 8) & 0xFF);
    byte b = (byte) (rgb24 & 0xFF);
    int outSize = pixelCount * 3;
    byte[] dst = ensureOutBuf(outSize);
    for (int i = 0; i < outSize; i += 3) {
      dst[i] = r;
      dst[i + 1] = g;
      dst[i + 2] = b;
    }
    ByteBuf pixels = ctx.alloc().buffer(outSize, outSize);
    pixels.writeBytes(dst, 0, outSize);
    out.add(
        new RawImageRect(
            rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width() * 3));
  }

  private void decodeJpeg(
      ChannelHandlerContext ctx, byte[] jpegBytes, int jpegLen, List<Object> out)
      throws IOException {
    int width = rect.width();
    int height = rect.height();
    int outSize = width * height * 3;
    byte[] dst = ensureOutBuf(outSize);
    jpegDecoder.decodeRgb24(jpegBytes, jpegLen, width, height, dst);

    ByteBuf pixels = ctx.alloc().buffer(outSize, outSize);
    pixels.writeBytes(dst, 0, outSize);
    out.add(new RawImageRect(rect.x(), rect.y(), width, height, pixels, width * 3));
  }

  private void emitBasicRect(
      ChannelHandlerContext ctx,
      int filterId,
      int paletteSize,
      byte[] paletteRgb,
      byte[] data,
      List<Object> out) {
    int width = rect.width();
    int height = rect.height();
    int pixelCount = width * height;

    if (bpp == 1) {
      ByteBuf pixels = ctx.alloc().buffer(pixelCount, pixelCount);
      if (filterId == FILTER_PALETTE) {
        byte[] dst = ensureOutBuf(pixelCount);
        if (paletteSize <= 2) {
          int rowBytes = (width + 7) / 8;
          int pos = 0;
          for (int y = 0; y < height; y++) {
            int rowOff = y * rowBytes;
            for (int x = 0; x < width; x++) {
              int bit = (data[rowOff + (x >> 3)] >> (7 - (x & 7))) & 1;
              dst[pos++] = paletteRgb[bit];
            }
          }
        } else {
          for (int i = 0; i < pixelCount; i++) {
            dst[i] = paletteRgb[data[i] & 0xFF];
          }
        }
        pixels.writeBytes(dst, 0, pixelCount);
      } else {
        pixels.writeBytes(data, 0, pixelCount);
      }
      out.add(new RawImageRect(rect.x(), rect.y(), width, height, pixels, width));
      return;
    }

    int outSize = pixelCount * 3;
    ByteBuf pixels = ctx.alloc().buffer(outSize, outSize);
    if (filterId == FILTER_COPY && tight24Bit) {
      pixels.writeBytes(data, 0, outSize);
      out.add(new RawImageRect(rect.x(), rect.y(), width, height, pixels, width * 3));
      return;
    }

    byte[] dst = ensureOutBuf(outSize);
    if (filterId == FILTER_PALETTE) {
      if (paletteSize <= 2) {
        int rowBytes = (width + 7) / 8;
        int pos = 0;
        for (int y = 0; y < height; y++) {
          int rowOff = y * rowBytes;
          for (int x = 0; x < width; x++) {
            int pIdx = ((data[rowOff + (x >> 3)] >> (7 - (x & 7))) & 1) * 3;
            dst[pos++] = paletteRgb[pIdx];
            dst[pos++] = paletteRgb[pIdx + 1];
            dst[pos++] = paletteRgb[pIdx + 2];
          }
        }
      } else {
        int pos = 0;
        for (int i = 0; i < pixelCount; i++) {
          int pIdx = (data[i] & 0xFF) * 3;
          dst[pos++] = paletteRgb[pIdx];
          dst[pos++] = paletteRgb[pIdx + 1];
          dst[pos++] = paletteRgb[pIdx + 2];
        }
      }
    } else if (filterId == FILTER_GRADIENT && tight24Bit) {
      int rowStride = width * 3;
      ensureGradRows(rowStride);
      int[] prevRow = gradPrevRow;
      int[] currRow = gradCurrRow;
      java.util.Arrays.fill(prevRow, 0, rowStride, 0);
      int src = 0;
      int pos = 0;
      for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
          int baseIdx = x * 3;
          for (int c = 0; c < 3; c++) {
            int idx = baseIdx + c;
            int up = prevRow[idx];
            int left = x > 0 ? currRow[idx - 3] : 0;
            int upLeft = x > 0 ? prevRow[idx - 3] : 0;
            int est = up + left - upLeft;
            if (est < 0) {
              est = 0;
            } else if (est > 255) {
              est = 255;
            }
            int val = (est + (data[src++] & 0xFF)) & 0xFF;
            currRow[idx] = val;
            dst[pos++] = (byte) val;
          }
        }
        int[] swap = prevRow;
        prevRow = currRow;
        currRow = swap;
      }
    } else if (bpp == 2) {
      int pos = 0;
      for (int i = 0; i < pixelCount; i++) {
        int off = i * 2;
        int v =
            bigEndian
                ? ((data[off] & 0xFF) << 8) | (data[off + 1] & 0xFF)
                : (data[off] & 0xFF) | ((data[off + 1] & 0xFF) << 8);
        dst[pos++] = (byte) ((((v >> redShift) & redMax) * 255) / redMax);
        dst[pos++] = (byte) ((((v >> greenShift) & greenMax) * 255) / greenMax);
        dst[pos++] = (byte) ((((v >> blueShift) & blueMax) * 255) / blueMax);
      }
    } else {
      int pos = 0;
      for (int i = 0; i < pixelCount; i++) {
        int off = i * 4;
        dst[pos++] = data[off + redPos];
        dst[pos++] = data[off + 1];
        dst[pos++] = data[off + bluePos];
      }
    }
    pixels.writeBytes(dst, 0, outSize);
    out.add(new RawImageRect(rect.x(), rect.y(), width, height, pixels, width * 3));
  }

  private void readPalette(ByteBuf in, int paletteSize, byte[] paletteOut) {
    if (bpp == 1) {
      in.readBytes(paletteOut, 0, paletteSize);
      return;
    }
    for (int i = 0; i < paletteSize; i++) {
      int rgb = readTpixelAsRgb24(in);
      int off = i * 3;
      paletteOut[off] = (byte) ((rgb >> 16) & 0xFF);
      paletteOut[off + 1] = (byte) ((rgb >> 8) & 0xFF);
      paletteOut[off + 2] = (byte) (rgb & 0xFF);
    }
  }

  private int readTpixelAsRgb24(ByteBuf in) {
    if (tight24Bit) {
      return in.readUnsignedMedium();
    }
    if (bpp == 2) {
      int v = bigEndian ? in.readUnsignedShort() : in.readUnsignedShortLE();
      int r = (((v >> redShift) & redMax) * 255) / redMax;
      int g = (((v >> greenShift) & greenMax) * 255) / greenMax;
      int b = (((v >> blueShift) & blueMax) * 255) / blueMax;
      return (r << 16) | (g << 8) | b;
    }
    return bigEndian ? (in.readInt() >>> 8) : (in.readIntLE() & 0xFFFFFF);
  }

  private static int readCompactLength(ByteBuf in) {
    if (!in.isReadable()) {
      return -1;
    }
    int b0 = in.readUnsignedByte();
    int len = b0 & 0x7F;
    if ((b0 & 0x80) == 0) {
      return len;
    }
    if (!in.isReadable()) {
      return -1;
    }
    int b1 = in.readUnsignedByte();
    len |= (b1 & 0x7F) << 7;
    if ((b1 & 0x80) == 0) {
      return len;
    }
    if (!in.isReadable()) {
      return -1;
    }
    int b2 = in.readUnsignedByte();
    len |= b2 << 14;
    return len;
  }

  private static void inflate(
      Inflater inflater, byte[] compressed, int compressedLen, byte[] out, int expectedLen)
      throws DataFormatException {
    inflater.setInput(compressed, 0, compressedLen);
    int offset = 0;
    while (offset < expectedLen) {
      int count = inflater.inflate(out, offset, expectedLen - offset);
      if (count == 0) {
        if (inflater.needsInput() || inflater.needsDictionary() || inflater.finished()) {
          break;
        }
        throw new DataFormatException("Inflater made no progress");
      } else {
        offset += count;
      }
    }
    if (offset != expectedLen) {
      throw new DataFormatException(
          "Tight payload inflated to " + offset + " bytes; expected " + expectedLen);
    }
  }

  private byte[] ensureCompressedBuf(int len) {
    if (compressedBuf.length < len) {
      compressedBuf = new byte[len];
    }
    return compressedBuf;
  }

  private byte[] ensureInflateBuf(int len) {
    if (inflateBuf.length < len) {
      inflateBuf = new byte[len];
    }
    return inflateBuf;
  }

  private byte[] ensureOutBuf(int len) {
    if (outBuf.length < len) {
      outBuf = new byte[len];
    }
    return outBuf;
  }

  private void ensureGradRows(int len) {
    if (gradPrevRow.length < len) {
      gradPrevRow = new int[len];
      gradCurrRow = new int[len];
    }
  }

  @Override
  public void close() {
    for (Inflater inflater : inflaters) {
      inflater.end();
    }
    jpegDecoder.close();
  }
}
