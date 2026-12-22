package org.jfxvnc.net.rfb.codec.decoder.rect;

import java.util.Comparator;
import java.util.ServiceLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Service provider interface (SPI) for pluggable {@link JpegDecoder} backends (for example, the
 * optional {@code jfxvnc-turbojpeg} native {@code libjpeg-turbo} module).
 *
 * <p>Register implementations in {@code
 * META-INF/services/org.jfxvnc.net.rfb.codec.decoder.rect.JpegDecoderProvider}.
 */
public interface JpegDecoderProvider {

  /**
   * Selection priority (higher wins). Native decoders typically return {@code 100}; the built-in
   * {@link ImageIoJpegDecoder} fallback has priority {@code 0}.
   */
  int priority();

  /**
   * Returns {@code true} if this provider's underlying decoder (including any required native
   * libraries) is available in the current runtime environment.
   */
  boolean isAvailable();

  /** Creates a new {@link JpegDecoder} instance for a single connection/pipeline. */
  JpegDecoder create();

  /**
   * Discovers the highest-priority available {@link JpegDecoderProvider} via {@link ServiceLoader}
   * and returns a new {@link JpegDecoder}, falling back to {@link ImageIoJpegDecoder}.
   */
  static JpegDecoder resolveDefault() {
    Logger logger = LoggerFactory.getLogger(JpegDecoderProvider.class);
    try {
      return ServiceLoader.load(JpegDecoderProvider.class).stream()
          .map(ServiceLoader.Provider::get)
          .sorted(Comparator.comparingInt(JpegDecoderProvider::priority).reversed())
          .filter(provider -> {
            try {
              return provider.isAvailable();
            } catch (Throwable t) {
              logger.debug(
                  "JPEG decoder provider {} unavailable: {}",
                  provider.getClass().getName(),
                  t.getMessage());
              return false;
            }
          })
          .findFirst()
          .map(provider -> {
            JpegDecoder decoder = provider.create();
            logger.debug(
                "Selected JPEG decoder backend: {} (priority={})",
                decoder.name(),
                provider.priority());
            return decoder;
          })
          .orElseGet(ImageIoJpegDecoder::new);
    } catch (Throwable t) {
      logger.warn("Failed to discover JPEG decoder providers, using ImageIO fallback", t);
      return new ImageIoJpegDecoder();
    }
  }
}
