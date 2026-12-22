package org.jfxvnc.turbojpeg;

import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import java.io.IOException;
import java.util.Objects;
import org.jfxvnc.net.rfb.codec.decoder.rect.JpegDecoder;

/**
 * SIMD-accelerated {@link JpegDecoder} backed by native {@code libjpeg-turbo}.
 *
 * <p>Decompresses JPEG tiles directly into packed RGB24 ({@code TJPF_RGB}) without intermediate
 * {@code BufferedImage} allocations or BGR-to-RGB byte swaps.
 */
public final class TurboJpegDecoder implements JpegDecoder {

  private static final int DECODE_FLAGS =
      TurboJpegLibrary.TJFLAG_FASTDCT | TurboJpegLibrary.TJFLAG_FASTUPSAMPLE;

  private final TurboJpegLibrary lib;
  private Pointer handle;
  private final IntByReference widthRef = new IntByReference();
  private final IntByReference heightRef = new IntByReference();
  private final IntByReference subsampRef = new IntByReference();

  public TurboJpegDecoder(TurboJpegLibrary lib) {
    this.lib = Objects.requireNonNull(lib, "lib must not be null");
    this.handle = lib.tjInitDecompress();
    if (this.handle == null) {
      throw new IllegalStateException("tjInitDecompress failed: " + lib.tjGetErrorStr());
    }
  }

  @Override
  public void decodeRgb24(
      byte[] jpegBytes, int jpegLen, int expectedWidth, int expectedHeight, byte[] outRgb24)
      throws IOException {
    if (handle == null) {
      throw new IOException("TurboJpegDecoder is closed");
    }
    NativeLong size = new NativeLong(jpegLen);
    if (lib.tjDecompressHeader2(handle, jpegBytes, size, widthRef, heightRef, subsampRef) != 0) {
      throw new IOException("tjDecompressHeader2 failed: " + lib.tjGetErrorStr());
    }
    int w = widthRef.getValue();
    int h = heightRef.getValue();
    if (w != expectedWidth || h != expectedHeight) {
      throw new IOException(
          "JPEG dimensions "
              + w
              + "x"
              + h
              + " do not match expected tile "
              + expectedWidth
              + "x"
              + expectedHeight);
    }
    int rc =
        lib.tjDecompress2(
            handle,
            jpegBytes,
            size,
            outRgb24,
            expectedWidth,
            expectedWidth * 3,
            expectedHeight,
            TurboJpegLibrary.TJPF_RGB,
            DECODE_FLAGS);
    if (rc != 0) {
      throw new IOException("tjDecompress2 failed: " + lib.tjGetErrorStr());
    }
  }

  @Override
  public String name() {
    return "libjpeg-turbo";
  }

  @Override
  public void close() {
    if (handle != null) {
      lib.tjDestroy(handle);
      handle = null;
    }
  }
}
