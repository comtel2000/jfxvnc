package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.decoder.rect.FrameRect;
import org.jfxvnc.net.rfb.codec.decoder.rect.RawRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.RreRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.ZlibRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.ZrleRectDecoder;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.DefaultProtocolConfiguration;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.jfxvnc.net.rfb.render.rect.ZlibImageRect;
import org.junit.jupiter.api.Test;

class DecoderAndConfigTest {

  @Test
  void defaultProtocolConfigurationDefaultsAndMutators() {
    DefaultProtocolConfiguration config = new DefaultProtocolConfiguration();
    assertEquals("127.0.0.1", config.getHost());
    assertEquals(5900, config.getPort());
    assertEquals(5500, config.getListeningPort());
    assertEquals(ProtocolVersion.RFB_3_8, config.getVersion());
    assertEquals(SecurityType.VNC_Auth, config.getSecurity());
    assertTrue(config.isShared());
    assertFalse(config.isSsl());
    assertTrue(config.isZrleEnc());
    assertTrue(config.isRreEnc());
    assertTrue(config.isHextileEnc());
    assertEquals(0, config.getTargetFps());

    config.setHost("10.0.0.1");
    config.setPort(5901);
    config.setSsl(true);
    config.setZlibEnc(true);
    config.setTargetFps(60);
    assertEquals("10.0.0.1", config.getHost());
    assertEquals(5901, config.getPort());
    assertTrue(config.isSsl());
    assertTrue(config.isZlibEnc());
    assertEquals(60, config.getTargetFps());
  }

  @Test
  void rawRectDecoderConvertsLittleEndianBgrxToRgb() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel();
    try {
      RawRectDecoder decoder = new RawRectDecoder(PixelFormat.RGB_888);
      decoder.setRect(new FrameRect(0, 0, 2, 1, Encoding.RAW));

      ByteBuf in =
          Unpooled.wrappedBuffer(
              new byte[] {
                (byte) 0x11, (byte) 0x22, (byte) 0x33, 0x00,
                (byte) 0x44, (byte) 0x55, (byte) 0x66, 0x00
              });
      List<Object> out = new ArrayList<>();
      assertTrue(decoder.decode(createContext(channel), in, out));
      assertEquals(1, out.size());
      RawImageRect rect = assertInstanceOf(RawImageRect.class, out.get(0));
      try {
        ByteBuf pixels = rect.pixels();
        assertEquals(6, pixels.readableBytes());
        assertEquals(0x33, pixels.readUnsignedByte());
        assertEquals(0x22, pixels.readUnsignedByte());
        assertEquals(0x11, pixels.readUnsignedByte());
        assertEquals(0x66, pixels.readUnsignedByte());
        assertEquals(0x55, pixels.readUnsignedByte());
        assertEquals(0x44, pixels.readUnsignedByte());
      } finally {
        rect.release();
        in.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void rawRectDecoderSupports16BitRgb555() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel();
    try {
      RawRectDecoder decoder = new RawRectDecoder(PixelFormat.RGB_555);
      decoder.setRect(new FrameRect(0, 0, 1, 1, Encoding.RAW));

      // Pure red in RGB_555 (redShift=10, redMax=31 -> 31 << 10 = 0x7C00, little-endian: 0x00,
      // 0x7C)
      ByteBuf in = Unpooled.buffer(2);
      in.writeShortLE(0x7C00);
      List<Object> out = new ArrayList<>();
      assertTrue(decoder.decode(createContext(channel), in, out));
      RawImageRect rect = assertInstanceOf(RawImageRect.class, out.get(0));
      try {
        ByteBuf pixels = rect.pixels();
        assertEquals(3, pixels.readableBytes());
        assertEquals(255, pixels.readUnsignedByte());
        assertEquals(0, pixels.readUnsignedByte());
        assertEquals(0, pixels.readUnsignedByte());
      } finally {
        rect.release();
        in.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void zlibRectDecoderInflatesAndConsumesInput() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel();
    try {
      ZlibRectDecoder decoder = new ZlibRectDecoder(PixelFormat.RGB_888);
      decoder.setRect(new FrameRect(0, 0, 1, 1, Encoding.ZLIB));

      byte[] rawPixel = new byte[] {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC, 0x00};
      byte[] compressed = deflate(rawPixel);

      ByteBuf in = Unpooled.buffer(4 + compressed.length);
      in.writeInt(compressed.length);
      in.writeBytes(compressed);

      List<Object> out = new ArrayList<>();
      assertTrue(decoder.decode(createContext(channel), in, out));
      assertEquals(0, in.readableBytes());
      ZlibImageRect rect = assertInstanceOf(ZlibImageRect.class, out.get(0));
      try {
        ByteBuf pixels = rect.pixels();
        assertEquals(3, pixels.readableBytes());
        assertEquals(0xCC, pixels.readUnsignedByte());
        assertEquals(0xBB, pixels.readUnsignedByte());
        assertEquals(0xAA, pixels.readUnsignedByte());
      } finally {
        rect.release();
        in.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void rreRectDecoderFillsBackgroundAndSubrect() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel();
    try {
      RreRectDecoder decoder = new RreRectDecoder(PixelFormat.RGB_888);
      decoder.setRect(new FrameRect(0, 0, 2, 2, Encoding.RRE));

      ByteBuf in = Unpooled.buffer();
      in.writeInt(1); // 1 subrect
      // background pixel BGRX: (0x01, 0x02, 0x03, 0x00) -> RGB (3,2,1)
      in.writeBytes(new byte[] {0x01, 0x02, 0x03, 0x00});
      // subrect at (1,1,1x1) with BGRX (0x10, 0x20, 0x30, 0x00) -> RGB (0x30,0x20,0x10)
      in.writeBytes(new byte[] {0x10, 0x20, 0x30, 0x00});
      in.writeShort(1).writeShort(1).writeShort(1).writeShort(1);

      List<Object> out = new ArrayList<>();
      assertTrue(decoder.decode(createContext(channel), in, out));
      RawImageRect rect = assertInstanceOf(RawImageRect.class, out.get(0));
      try {
        ByteBuf pixels = rect.pixels();
        assertEquals(12, pixels.readableBytes());
        // pixel (0,0) = background
        assertEquals(0x03, pixels.getUnsignedByte(0));
        assertEquals(0x02, pixels.getUnsignedByte(1));
        assertEquals(0x01, pixels.getUnsignedByte(2));
        // pixel (1,1) = index 3 -> byte offset 9
        assertEquals(0x30, pixels.getUnsignedByte(9));
        assertEquals(0x20, pixels.getUnsignedByte(10));
        assertEquals(0x10, pixels.getUnsignedByte(11));
      } finally {
        rect.release();
        in.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void zrleRectDecoderDecodesSolidTile() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel();
    try {
      ZrleRectDecoder decoder = new ZrleRectDecoder(PixelFormat.RGB_888);
      decoder.setRect(new FrameRect(0, 0, 2, 2, Encoding.ZRLE));

      // Subencoding 1 (solid) + 3-byte little-endian CPIXEL (B=0x10, G=0x20, R=0x30)
      byte[] tilePayload = new byte[] {0x01, 0x10, 0x20, 0x30};
      byte[] compressed = deflate(tilePayload);

      ByteBuf in = Unpooled.buffer(4 + compressed.length);
      in.writeInt(compressed.length);
      in.writeBytes(compressed);

      List<Object> out = new ArrayList<>();
      assertTrue(decoder.decode(createContext(channel), in, out));
      assertEquals(0, in.readableBytes());
      RawImageRect rect = assertInstanceOf(RawImageRect.class, out.get(0));
      try {
        ByteBuf pixels = rect.pixels();
        assertEquals(12, pixels.readableBytes());
        for (int i = 0; i < 4; i++) {
          assertEquals(0x30, pixels.readUnsignedByte());
          assertEquals(0x20, pixels.readUnsignedByte());
          assertEquals(0x10, pixels.readUnsignedByte());
        }
      } finally {
        rect.release();
        in.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void imageRectAndColourMapUseIdentityEqualityAfterRelease() {
    ByteBuf b1 = Unpooled.buffer(4).writeInt(0x11223344);
    ByteBuf b2 = Unpooled.buffer(4).writeInt(0x11223344);
    RawImageRect r1 = new RawImageRect(0, 0, 1, 1, b1, 3);
    RawImageRect r2 = new RawImageRect(0, 0, 1, 1, b2, 3);
    r1.release();
    try {
      // Must not access released ByteBuf (IllegalReferenceCountException)
      assertNotEquals(r1, r2);
      assertEquals(r1, r1);
    } finally {
      r2.release();
    }

    ByteBuf c1 = Unpooled.buffer(6).writeZero(6);
    ByteBuf c2 = Unpooled.buffer(6).writeZero(6);
    org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent cm1 =
        new org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent(0, 1, c1);
    org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent cm2 =
        new org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent(0, 1, c2);
    cm1.release();
    try {
      assertNotEquals(cm1, cm2);
    } finally {
      cm2.release();
    }

    // Distinct CopyImageRect events with identical coordinates must not be deduplicated
    assertNotEquals(
        new org.jfxvnc.net.rfb.render.rect.CopyImageRect(0, 0, 100, 100, 0, 16),
        new org.jfxvnc.net.rfb.render.rect.CopyImageRect(0, 0, 100, 100, 0, 16));
  }

  private static byte[] deflate(byte[] input) {
    byte[] out = new byte[Math.max(64, input.length * 2)];
    Deflater deflater = new Deflater();
    deflater.setInput(input);
    deflater.finish();
    int len = deflater.deflate(out);
    deflater.end();
    byte[] trimmed = new byte[len];
    System.arraycopy(out, 0, trimmed, 0, len);
    return trimmed;
  }

  private static io.netty.channel.ChannelHandlerContext createContext(EmbeddedChannel channel) {
    channel.pipeline().addLast(new io.netty.channel.ChannelInboundHandlerAdapter());
    return channel.pipeline().firstContext();
  }
}
