package org.jfxvnc.turbojpeg;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ServiceLoader;
import javax.imageio.ImageIO;
import org.jfxvnc.net.rfb.codec.decoder.rect.JpegDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.JpegDecoderProvider;
import org.junit.jupiter.api.Test;

class TurboJpegDecoderTest {

  @Test
  void serviceLoaderDiscoversTurboJpegProvider() {
    boolean found =
        ServiceLoader.load(JpegDecoderProvider.class).stream()
            .anyMatch(p -> p.type() == TurboJpegDecoderProvider.class);
    assertTrue(found, "TurboJpegDecoderProvider should be registered via META-INF/services");
  }

  @Test
  void resolveDefaultFallsBackOrUsesTurboJpegCleanly() throws Exception {
    BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    g.setColor(new Color(40, 180, 90));
    g.fillRect(0, 0, 16, 16);
    g.dispose();

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    assertTrue(ImageIO.write(img, "jpeg", baos));
    byte[] jpegBytes = baos.toByteArray();

    try (JpegDecoder decoder = JpegDecoderProvider.resolveDefault()) {
      assertNotNull(decoder);
      TurboJpegDecoderProvider provider = new TurboJpegDecoderProvider();
      if (provider.isAvailable()) {
        assertEquals("libjpeg-turbo", decoder.name());
      } else {
        assertEquals("ImageIO", decoder.name());
      }

      byte[] rgb24 = new byte[16 * 16 * 3];
      decoder.decodeRgb24(jpegBytes, jpegBytes.length, 16, 16, rgb24);

      int r = rgb24[0] & 0xFF;
      int gr = rgb24[1] & 0xFF;
      int b = rgb24[2] & 0xFF;
      assertTrue(Math.abs(r - 40) < 15, "Red channel mismatch: " + r);
      assertTrue(Math.abs(gr - 180) < 15, "Green channel mismatch: " + gr);
      assertTrue(Math.abs(b - 90) < 15, "Blue channel mismatch: " + b);
    }
  }
}
