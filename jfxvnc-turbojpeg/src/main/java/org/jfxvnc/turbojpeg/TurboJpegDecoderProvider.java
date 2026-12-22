package org.jfxvnc.turbojpeg;

import org.jfxvnc.net.rfb.codec.decoder.rect.JpegDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.JpegDecoderProvider;

/**
 * {@link JpegDecoderProvider} exposing native {@code libjpeg-turbo} decoding when the native {@code
 * turbojpeg} shared library is installed on the host system.
 */
public final class TurboJpegDecoderProvider implements JpegDecoderProvider {

  public static final int PRIORITY = 100;

  @Override
  public int priority() {
    return PRIORITY;
  }

  @Override
  public boolean isAvailable() {
    return TurboJpegLibrary.Loader.get() != null;
  }

  @Override
  public JpegDecoder create() {
    TurboJpegLibrary lib = TurboJpegLibrary.Loader.get();
    if (lib == null) {
      throw new IllegalStateException("Native libjpeg-turbo library is not available");
    }
    return new TurboJpegDecoder(lib);
  }
}
