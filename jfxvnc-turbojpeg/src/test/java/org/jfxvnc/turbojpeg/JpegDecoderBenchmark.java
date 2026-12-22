package org.jfxvnc.turbojpeg;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.jfxvnc.net.rfb.codec.decoder.rect.ImageIoJpegDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.JpegDecoder;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH microbenchmark comparing TightVNC JPEG tile decoding across three implementations:
 *
 * <ul>
 *   <li>{@code legacyImageIoRead}: uncached {@link ImageIO#read} + {@code BufferedImage.getRGB}
 *   <li>{@code optimizedImageIo}: {@link ImageIoJpegDecoder} (reused {@code ImageReader}, in-memory
 *       stream, direct {@code DataBufferByte} extraction)
 *   <li>{@code nativeTurboJpeg}: {@link TurboJpegDecoder} (native {@code libjpeg-turbo} SIMD via
 *       JNA directly into RGB24)
 * </ul>
 *
 * <p>Run via {@code mise run bench-jpeg}.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
@State(Scope.Thread)
public class JpegDecoderBenchmark {

  @Param({"128x64", "512x512"})
  public String tileSize;

  private int width;
  private int height;
  private byte[] jpegBytes;
  private byte[] outRgb24;
  private int[] legacyRowBuf;

  private JpegDecoder optimizedImageIo;
  private JpegDecoder nativeTurboJpeg;

  @Setup(Level.Trial)
  public void setup() throws IOException {
    String[] parts = tileSize.split("x");
    width = Integer.parseInt(parts[0]);
    height = Integer.parseInt(parts[1]);

    jpegBytes = generateRealisticJpeg(width, height);
    outRgb24 = new byte[width * height * 3];
    legacyRowBuf = new int[width];

    optimizedImageIo = new ImageIoJpegDecoder();
    TurboJpegDecoderProvider provider = new TurboJpegDecoderProvider();
    if (!provider.isAvailable()) {
      throw new IllegalStateException("Native libjpeg-turbo is not available for benchmark");
    }
    nativeTurboJpeg = provider.create();
  }

  @TearDown(Level.Trial)
  public void tearDown() {
    if (optimizedImageIo != null) {
      optimizedImageIo.close();
    }
    if (nativeTurboJpeg != null) {
      nativeTurboJpeg.close();
    }
  }

  @Benchmark
  public void legacyImageIoRead(Blackhole bh) throws IOException {
    BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpegBytes));
    int pos = 0;
    for (int y = 0; y < height; y++) {
      img.getRGB(0, y, width, 1, legacyRowBuf, 0, width);
      for (int x = 0; x < width; x++) {
        int argb = legacyRowBuf[x];
        outRgb24[pos++] = (byte) ((argb >> 16) & 0xFF);
        outRgb24[pos++] = (byte) ((argb >> 8) & 0xFF);
        outRgb24[pos++] = (byte) (argb & 0xFF);
      }
    }
    bh.consume(outRgb24);
  }

  @Benchmark
  public void optimizedImageIo(Blackhole bh) throws IOException {
    optimizedImageIo.decodeRgb24(jpegBytes, jpegBytes.length, width, height, outRgb24);
    bh.consume(outRgb24);
  }

  @Benchmark
  public void nativeTurboJpeg(Blackhole bh) throws IOException {
    nativeTurboJpeg.decodeRgb24(jpegBytes, jpegBytes.length, width, height, outRgb24);
    bh.consume(outRgb24);
  }

  private static byte[] generateRealisticJpeg(int w, int h) throws IOException {
    BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    g.setPaint(new GradientPaint(0, 0, new Color(25, 45, 95), w, h, new Color(220, 140, 60)));
    g.fillRect(0, 0, w, h);
    Random rng = new Random(42);
    for (int i = 0; i < 64; i++) {
      g.setColor(new Color(rng.nextInt(256), rng.nextInt(256), rng.nextInt(256)));
      g.fillRect(rng.nextInt(w), rng.nextInt(h), Math.max(4, w / 16), Math.max(4, h / 16));
    }
    g.dispose();

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    ImageIO.write(img, "jpeg", baos);
    return baos.toByteArray();
  }
}
