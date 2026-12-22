package org.jfxvnc.net.rfb.codec.decoder.rect;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Default pure-JDK {@link JpegDecoder} backed by a reused {@link ImageReader} and in-memory {@link
 * MemoryCacheImageInputStream} (avoiding per-tile SPI lookup and disk-backed ImageIO temp files).
 */
public final class ImageIoJpegDecoder implements JpegDecoder {

  private ImageReader jpegReader;
  private ImageReadParam jpegReadParam;
  private int[] rowBuf = new int[0];

  private ImageReader getJpegReader() throws IOException {
    if (jpegReader == null) {
      Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("jpeg");
      if (!readers.hasNext()) {
        throw new IOException("No ImageIO JPEG reader available");
      }
      jpegReader = readers.next();
      jpegReadParam = jpegReader.getDefaultReadParam();
    }
    return jpegReader;
  }

  @Override
  public void decodeRgb24(
      byte[] jpegBytes, int jpegLen, int expectedWidth, int expectedHeight, byte[] outRgb24)
      throws IOException {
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
      throw new IOException("ImageIO returned null image for JPEG payload");
    }

    int outSize = expectedWidth * expectedHeight * 3;
    if (img.getType() == BufferedImage.TYPE_3BYTE_BGR
        && img.getWidth() == expectedWidth
        && img.getHeight() == expectedHeight) {
      byte[] bgr = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
      for (int i = 0; i < outSize; i += 3) {
        outRgb24[i] = bgr[i + 2];
        outRgb24[i + 1] = bgr[i + 1];
        outRgb24[i + 2] = bgr[i];
      }
      return;
    }

    if (rowBuf.length < expectedWidth) {
      rowBuf = new int[expectedWidth];
    }
    int pos = 0;
    for (int y = 0; y < expectedHeight; y++) {
      img.getRGB(0, y, expectedWidth, 1, rowBuf, 0, expectedWidth);
      for (int x = 0; x < expectedWidth; x++) {
        int argb = rowBuf[x];
        outRgb24[pos++] = (byte) ((argb >> 16) & 0xFF);
        outRgb24[pos++] = (byte) ((argb >> 8) & 0xFF);
        outRgb24[pos++] = (byte) (argb & 0xFF);
      }
    }
  }

  @Override
  public String name() {
    return "ImageIO";
  }

  @Override
  public void close() {
    if (jpegReader != null) {
      jpegReader.dispose();
      jpegReader = null;
      jpegReadParam = null;
    }
  }
}
