package org.jfxvnc.net.rfb.codec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Encoding types <code>
 * 0 Raw<br>
 * 1 CopyRect<br>
 * 2 RRE<br>
 * 4 coRRE<br>
 * 5 Hextile<br>
 * 4 CoRRE<br>
 * 6 zlib<br>
 * 7 tight<br>
 * 8 zlibhex<br>
 * 15 TRLE<br>
 * 16 ZRLE<br>
 * 17 Hitachi ZYWRLE<br>
 * 18 Adam Walling XZ<br>
 * 19 Adam Walling XZYW<br>
 * -1 to -222<br>
 * -223 DesktopSize pseudo-encoding<br>
 * -224 to -238<br>
 * -239 Cursor pseudo-encoding<br>
 * -240 to -256 tight options<br>
 * -257 to -272 Anthony Liguori<br>
 * -273 to -304 VMWare<br>
 * -305 gii<br>
 * -306 popa<br>
 * -307 Peter Astrand DesktopName<br>
 * -308 Pierre Ossman ExtendedDesktopSize<br>
 * -309 Colin Dean xvp<br>
 * -310 OLIVE Call Control<br>
 * -311 CursorWithAlpha<br>
 * -412 to -512 TurboVNC fine-grained quality level<br>
 * -763 to -768 TurboVNC subsampling level<br>
 * 0x574d5600 to 0x574d56ff VMWare<br>
 * </code>
 */
public enum Encoding {
  UNKNOWN(Integer.MIN_VALUE),

  RAW(0),

  COPY_RECT(1),

  RRE(2),

  CO_RRE(4),

  HEXTILE(5),

  ZLIB(6),

  TIGHT(7),

  ZLIB_HEX(8),

  TRLE(15),

  ZRLE(16),

  H_ZYWRLE(17),

  AW_XZ(18),

  AW_XZYW(19),

  DESKTOP_SIZE(-223),

  LAST_RECT(-224),

  POINTER_POS(-232),

  CURSOR(-239),

  X_CURSOR(-240),

  QEMU_POINTER_MOTION_CHANGE(-257),

  QEMU_EXTENDED_KEY_EVENT(-258),

  QEMU_LED_STATE(-261),

  DESKTOP_NAME(-307),

  EXTENDED_DESKTOP_SIZE(-308),

  XVP(-309),

  FENCE(-312),

  CONTINUOUS_UPDATES(-313),

  CURSOR_WITH_ALPHA(-314),

  EXTENDED_CLIPBOARD(0xC0A1E5CE);

  /** TurboVNC chroma subsampling pseudo-encoding: 4:4:4 (no subsampling). */
  public static final int SUBSAMPLING_444 = -768;

  /** TurboVNC chroma subsampling pseudo-encoding: 4:2:2 (2x horizontal). */
  public static final int SUBSAMPLING_422 = -767;

  /** TurboVNC chroma subsampling pseudo-encoding: 4:2:0 (2x horizontal &amp; vertical). */
  public static final int SUBSAMPLING_420 = -766;

  /** TurboVNC chroma subsampling pseudo-encoding: grayscale. */
  public static final int SUBSAMPLING_GRAY = -765;

  /** TurboVNC chroma subsampling pseudo-encoding: 4:1:1 (4x horizontal). */
  public static final int SUBSAMPLING_411 = -764;

  /** TurboVNC chroma subsampling pseudo-encoding: 4:4:0 (2x vertical). */
  public static final int SUBSAMPLING_440 = -763;

  private static Logger logger = LoggerFactory.getLogger(Encoding.class);

  private final int type;

  private Encoding(int type) {
    this.type = type;
  }

  public static Encoding valueOf(int type) {
    for (Encoding e : values()) {
      if (e.type == type) {
        return e;
      }
    }
    logger.error("unknown encoding: {}", type);
    return UNKNOWN;
  }

  public int getType() {
    return type;
  }

  /**
   * TightVNC JPEG quality level pseudo-encoding ({@code -32} = lowest .. {@code -23} = highest).
   */
  public static int jpegQualityLevel(int level) {
    return -32 + Math.clamp(level, 0, 9);
  }

  /** TightVNC compression level pseudo-encoding ({@code -256} = fastest .. {@code -247} = best). */
  public static int compressionLevel(int level) {
    return -256 + Math.clamp(level, 0, 9);
  }

  /**
   * TurboVNC fine-grained JPEG quality pseudo-encoding ({@code -512} = quality 0 .. {@code -412} =
   * quality 100).
   */
  public static int fineGrainedJpegQuality(int quality) {
    return -512 + Math.clamp(quality, 0, 100);
  }

  /** TurboVNC chroma subsampling pseudo-encoding ({@code -768} = 4:4:4 .. {@code -763} = 4:4:0). */
  public static int subsamplingLevel(int code) {
    return Math.clamp(code, SUBSAMPLING_444, SUBSAMPLING_440);
  }
}
