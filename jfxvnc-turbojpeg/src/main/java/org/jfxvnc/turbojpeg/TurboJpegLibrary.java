package org.jfxvnc.turbojpeg;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Minimal JNA binding to the native {@code libturbojpeg} C API (libjpeg-turbo 2.x / 3.x).
 *
 * <p>Resolves the native library from the optional {@code -Djfxvnc.turbojpeg.path} system property
 * first, then standard platform library names ({@code turbojpeg}, {@code libturbojpeg}, {@code
 * turbojpeg-0}).
 */
interface TurboJpegLibrary extends Library {

  /** {@code TJPF_RGB}: 3 bytes per pixel in {@code R, G, B} order. */
  int TJPF_RGB = 0;

  /** {@code TJFLAG_FASTUPSAMPLE}: use fastest chrominance upsampling algorithm. */
  int TJFLAG_FASTUPSAMPLE = 256;

  /** {@code TJFLAG_FASTDCT}: use fastest DCT/IDCT algorithm. */
  int TJFLAG_FASTDCT = 2048;

  String PATH_PROPERTY = "jfxvnc.turbojpeg.path";

  Pointer tjInitDecompress();

  int tjDecompressHeader2(
      Pointer handle,
      byte[] jpegBuf,
      NativeLong jpegSize,
      IntByReference width,
      IntByReference height,
      IntByReference jpegSubsamp);

  int tjDecompress2(
      Pointer handle,
      byte[] jpegBuf,
      NativeLong jpegSize,
      byte[] dstBuf,
      int width,
      int pitch,
      int height,
      int pixelFormat,
      int flags);

  int tjDestroy(Pointer handle);

  String tjGetErrorStr();

  final class Loader {
    private static final Logger logger = LoggerFactory.getLogger(TurboJpegLibrary.class);
    private static final TurboJpegLibrary INSTANCE = loadLibrary();

    private Loader() {}

    static TurboJpegLibrary get() {
      return INSTANCE;
    }

    private static TurboJpegLibrary loadLibrary() {
      List<String> candidates = new ArrayList<>();
      String explicit = System.getProperty(PATH_PROPERTY);
      if (explicit != null && !explicit.isBlank()) {
        candidates.add(explicit.trim());
      }
      candidates.add("turbojpeg");
      candidates.add("libturbojpeg");
      candidates.add("turbojpeg-0");

      for (String name : candidates) {
        try {
          TurboJpegLibrary lib = Native.load(name, TurboJpegLibrary.class);
          logger.info("Loaded native libjpeg-turbo library: {}", name);
          return lib;
        } catch (UnsatisfiedLinkError | RuntimeException e) {
          logger.debug("libjpeg-turbo candidate '{}' not loaded: {}", name, e.getMessage());
        }
      }
      if (Platform.isMac()) {
        try {
          File extracted = Native.extractFromResourcePath("/darwin/libturbojpeg.dylib");
          TurboJpegLibrary lib = Native.load(extracted.getAbsolutePath(), TurboJpegLibrary.class);
          logger.info("Loaded bundled universal macOS libjpeg-turbo library");
          return lib;
        } catch (Throwable t) {
          logger.debug("Bundled universal macOS libjpeg-turbo not loaded: {}", t.getMessage());
        }
      }
      logger.debug(
          "Native libjpeg-turbo library not found (set -D{}=<path> to specify); "
              + "falling back to ImageIO JPEG decoder",
          PATH_PROPERTY);
      return null;
    }
  }
}
