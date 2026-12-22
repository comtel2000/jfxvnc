package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;

/**
 * RFB Tight ({@code 7}) rectangle decoder supporting all TightVNC sub-encodings:
 *
 * <ul>
 *   <li>{@code FILL} (solid color)
 *   <li>{@code JPEG} (lossy JPEG via a reused in-memory {@link ImageReader} with direct {@code
 *       DataBufferByte} extraction)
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

  private final boolean tight24Bit;
  private final int tpixelSize;
  private final Inflater[] inflaters = new Inflater[4];

  // Reusable scratch buffers to avoid per-tile heap allocations on the hot path
  private byte[] compressedBuf = new byte[4096];
  private byte[] inflateBuf = new byte[16384];
  private final byte[] paletteBuf = new byte[256 * 3];
  private byte[] outBuf = new byte[16384];
  private int[] gradPrevRow = new int[0];
  private int[] gradCurrRow = new int[0];
  private int[] jpegRowBuf = new int[0];

  // Cached JPEG ImageReader (avoids SPI lookup and disk-backed ImageIO temp files per tile)
  private ImageReader jpegReader;
  private ImageReadParam jpegReadParam;

  public TightRectDecoder(PixelFormat pixelFormat) {
    super(pixelFormat);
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
      uncompressedSize = paletteSize <= 2 ? ((width + 7) / 8) * height : width * height;
    } else if (filterId == FILTER_COPY || filterId == FILTER_GRADIENT) {
      uncompressedSize = width * height * tpixelSize;
    } else {
      throw new ProtocolException(
          VncErrorCode.PROTOCOL_DECODE_ERROR, "Unsupported Tight filter: " + filterId);
    }

    byte[] data = ensureInflateBuf(uncompressedSize);
    if (uncompressedSize < 12) {
      if (!in.isReadable(uncompressedSize)) {
        in.resetReaderIndex();
        return false;
      }
      resetRequestedStreams(ctrl);
      in.readBytes(data, 0, uncompressedSize);
    } else {
      int compressedLen = readCompactLength(in);
      if (compressedLen < 0 || !in.isReadable(compressedLen)) {
        in.resetReaderIndex();
        return false;
      }
      resetRequestedStreams(ctrl);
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

  private ImageReader getJpegReader() throws ProtocolException {
    if (jpegReader == null) {
      Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("jpeg");
      if (!readers.hasNext()) {
        throw new ProtocolException(VncErrorCode.PROTOCOL_DECODE_ERROR);
      }
      jpegReader = readers.next();
      jpegReadParam = jpegReader.getDefaultReadParam();
    }
    return jpegReader;
  }

  private void decodeJpeg(
      ChannelHandlerContext ctx, byte[] jpegBytes, int jpegLen, List<Object> out)
      throws IOException, ProtocolException {
    ImageReader reader = getJpegReader();
    BufferedImage img;
    try (ImageInputStream iis =
        new MemoryCacheImageInputStream(new ByteArrayInputStream(jpegBytes, 0, jpegLen))) {
      reader.setInput(iis, true, true);
      img = reader.read(0, jpegReadParam);
    } finally {
      reader.setInput(null);
    }
    if (img == null) {
      throw new ProtocolException(VncErrorCode.PROTOCOL_DECODE_ERROR);
    }
    int width = rect.width();
    int height = rect.height();
    int outSize = width * height * 3;
    byte[] dst = ensureOutBuf(outSize);

    if (img.getType() == BufferedImage.TYPE_3BYTE_BGR
        && img.getWidth() == width
        && img.getHeight() == height) {
      byte[] bgr = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
      for (int i = 0; i < outSize; i += 3) {
        dst[i] = bgr[i + 2];
        dst[i + 1] = bgr[i + 1];
        dst[i + 2] = bgr[i];
      }
    } else {
      int[] row = ensureJpegRowBuf(width);
      int pos = 0;
      for (int y = 0; y < height; y++) {
        img.getRGB(0, y, width, 1, row, 0, width);
        for (int x = 0; x < width; x++) {
          int argb = row[x];
          dst[pos++] = (byte) ((argb >> 16) & 0xFF);
          dst[pos++] = (byte) ((argb >> 8) & 0xFF);
          dst[pos++] = (byte) (argb & 0xFF);
        }
      }
    }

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
        if (inflater.needsInput() || inflater.needsDictionary()) {
          break;
        }
      } else {
        offset += count;
      }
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

  private int[] ensureJpegRowBuf(int width) {
    if (jpegRowBuf.length < width) {
      jpegRowBuf = new int[width];
    }
    return jpegRowBuf;
  }

  @Override
  public void close() {
    for (Inflater inflater : inflaters) {
      inflater.end();
    }
    if (jpegReader != null) {
      jpegReader.dispose();
      jpegReader = null;
    }
  }
}
