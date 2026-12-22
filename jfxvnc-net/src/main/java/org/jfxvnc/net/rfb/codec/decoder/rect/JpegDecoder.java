package org.jfxvnc.net.rfb.codec.decoder.rect;

import java.io.IOException;

/**
 * Pluggable JPEG decoder used by {@link TightRectDecoder} to decode Tight JPEG sub-encoding tiles
 * directly into packed 24-bit RGB bytes ({@code R, G, B} per pixel, row-major).
 *
 * <p>Implementations are discovered automatically via {@link JpegDecoderProvider} using {@link
 * java.util.ServiceLoader}. Each {@link TightRectDecoder} creates its own decoder instance (used
 * from a single Netty {@code EventLoop} thread) and closes it when the channel is torn down.
 */
public interface JpegDecoder extends AutoCloseable {

  /**
   * Decodes a JPEG image into packed 24-bit RGB bytes.
   *
   * @param jpegBytes buffer containing the compressed JPEG data starting at index {@code 0}
   * @param jpegLen number of valid JPEG bytes in {@code jpegBytes}
   * @param expectedWidth expected tile width in pixels
   * @param expectedHeight expected tile height in pixels
   * @param outRgb24 destination buffer with at least {@code expectedWidth * expectedHeight * 3}
   *     bytes
   * @throws IOException if the JPEG payload cannot be decoded
   */
  void decodeRgb24(
      byte[] jpegBytes, int jpegLen, int expectedWidth, int expectedHeight, byte[] outRgb24)
      throws IOException;

  /** Human-readable name of this decoder backend (for diagnostics/logging). */
  default String name() {
    return getClass().getSimpleName();
  }

  @Override
  default void close() {}
}
