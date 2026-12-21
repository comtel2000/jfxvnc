package org.jfxvnc.net.rfb.codec;

public record PixelFormat(
    int bitPerPixel,
    int depth,
    boolean bigEndian,
    boolean trueColor,
    int redMax,
    int greenMax,
    int blueMax,
    int redShift,
    int greenShift,
    int blueShift) {
  /** depth 24 (32bpp) little-endian rgb888 */
  public static final PixelFormat RGB_888 =
      new PixelFormat(32, 24, false, true, 255, 255, 255, 16, 8, 0);

  /** depth 15 (16bpp) little-endian rgb555 */
  public static final PixelFormat RGB_555 =
      new PixelFormat(16, 15, false, true, 31, 31, 31, 10, 5, 0);

  /** depth 16 (16bpp) little-endian rgb565 */
  public static final PixelFormat RGB_565 =
      new PixelFormat(16, 16, false, true, 31, 63, 31, 11, 5, 0);

  public int bytePerPixel() {
    return bitPerPixel < 9 ? 1 : bitPerPixel / 8;
  }
}
