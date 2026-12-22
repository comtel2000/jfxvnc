package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.decoder.rect.CopyRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.CursorRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.DesktopSizeRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.FrameRect;
import org.jfxvnc.net.rfb.codec.decoder.rect.HextileDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.RawRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.RreRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.UnknownRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.ZrleRectDecoder;
import org.jfxvnc.net.rfb.render.rect.CopyImageRect;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.jfxvnc.net.rfb.render.rect.HextileImageRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.junit.jupiter.api.Test;

class RectDecodersTest {

  private static final PixelFormat PF_8BPP = new PixelFormat(8, 8, false, false, 0, 0, 0, 0, 0, 0);
  private static final PixelFormat PF_32_BE =
      new PixelFormat(32, 24, true, true, 255, 255, 255, 16, 8, 0);

  @Test
  void hextileDecoderHandlesRawBgFgSubrectsAndMultiTileGrid() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    ChannelHandlerContext ctx = channel.pipeline().firstContext();
    try {
      // 18x18 grid => 4 tiles: (0,0 16x16), (16,0 2x16), (0,16 16x2), (16,16 2x2)
      HextileDecoder decoder = new HextileDecoder(PixelFormat.RGB_888);
      decoder.setRect(new FrameRect(0, 0, 18, 18, Encoding.HEXTILE));

      ByteBuf in = Unpooled.buffer();
      // Tile 0 (16x16): BG_FILL + FG_FILL + ANY_SUBRECT (1 monochrome subrect at (1,2) size 2x2)
      in.writeByte(HextileDecoder.BG_FILL | HextileDecoder.FG_FILL | HextileDecoder.ANY_SUBRECT);
      in.writeBytes(new byte[] {0x01, 0x02, 0x03, 0x00}); // BG -> RGB(3,2,1)
      in.writeBytes(new byte[] {0x10, 0x20, 0x30, 0x00}); // FG -> RGB(0x30,0x20,0x10)
      in.writeByte(1); // 1 subrect
      in.writeByte((1 << 4) | 2); // x=1, y=2
      in.writeByte((1 << 4) | 1); // w=2, h=2

      // Tile 1 (2x16): ANY_SUBRECT | SUBRECT_COLORED (inherits BG)
      in.writeByte(HextileDecoder.ANY_SUBRECT | HextileDecoder.SUBRECT_COLORED);
      in.writeByte(1);
      in.writeBytes(new byte[] {0x40, 0x50, 0x60, 0x00}); // RGB(0x60,0x50,0x40)
      in.writeByte(0x00); // x=0, y=0
      in.writeByte(0x00); // w=1, h=1

      // Tile 2 (16x2): RAW (32 pixels * 4 bytes)
      in.writeByte(HextileDecoder.RAW);
      for (int i = 0; i < 32; i++) {
        in.writeBytes(new byte[] {0x0A, 0x0B, 0x0C, 0x00});
      }

      // Tile 3 (2x2): solid inherited BG (type 0)
      in.writeByte(0);

      List<Object> out = new ArrayList<>();
      // Drive decoder until it returns true (state machine steps through tiles)
      int guard = 0;
      while (!decoder.decode(ctx, in, out) && guard++ < 50) {}

      assertEquals(1, out.size());
      HextileImageRect hex = assertInstanceOf(HextileImageRect.class, out.get(0));
      try {
        assertEquals(4, hex.rects().size());
        RawImageRect t0 = hex.rects().get(0);
        assertEquals(16, t0.width());
        assertEquals(16, t0.height());
        // Pixel (0,0) = BG RGB(3,2,1)
        assertEquals(0x03, t0.pixels().getUnsignedByte(0));
        // Pixel (1,2) = index (2*16 + 1)*3 = 99 -> FG RGB(0x30,0x20,0x10)
        assertEquals(0x30, t0.pixels().getUnsignedByte(99));
        assertEquals(0x20, t0.pixels().getUnsignedByte(100));
        assertEquals(0x10, t0.pixels().getUnsignedByte(101));

        RawImageRect t1 = hex.rects().get(1);
        assertEquals(2, t1.width());
        assertEquals(0x60, t1.pixels().getUnsignedByte(0));

        RawImageRect t2 = hex.rects().get(2);
        assertEquals(0x0C, t2.pixels().getUnsignedByte(0));
      } finally {
        hex.release();
        in.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void hextileDecoderSupports8BppRawAndSubrects() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    ChannelHandlerContext ctx = channel.pipeline().firstContext();
    try {
      HextileDecoder decoder = new HextileDecoder(PF_8BPP);
      decoder.setRect(new FrameRect(0, 0, 17, 2, Encoding.HEXTILE));

      ByteBuf in = Unpooled.buffer();
      // Tile 0 (16x2): BG_FILL + FG_FILL + ANY_SUBRECT
      in.writeByte(HextileDecoder.BG_FILL | HextileDecoder.FG_FILL | HextileDecoder.ANY_SUBRECT);
      in.writeByte(7);
      in.writeByte(9);
      in.writeByte(1);
      in.writeByte(0x00);
      in.writeByte(0x00);

      // Tile 1 (1x2): RAW 2 bytes
      in.writeByte(HextileDecoder.RAW);
      in.writeByte(42).writeByte(43);

      List<Object> out = new ArrayList<>();
      int guard = 0;
      while (!decoder.decode(ctx, in, out) && guard++ < 20) {}

      assertEquals(1, out.size());
      HextileImageRect hex = assertInstanceOf(HextileImageRect.class, out.get(0));
      try {
        assertEquals(2, hex.rects().size());
        assertEquals(9, hex.rects().get(0).pixels().getUnsignedByte(0));
        assertEquals(7, hex.rects().get(0).pixels().getUnsignedByte(1));
        assertEquals(42, hex.rects().get(1).pixels().getUnsignedByte(0));
        assertEquals(43, hex.rects().get(1).pixels().getUnsignedByte(1));
      } finally {
        hex.release();
        in.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void zrleDecoderHandlesRawPackedPalettePlainRleAndPaletteRle() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    ChannelHandlerContext ctx = channel.pipeline().firstContext();
    try {
      ZrleRectDecoder decoder = new ZrleRectDecoder(PixelFormat.RGB_888);

      // 1) Raw subencoding (0) for 2x1
      decodeZrlePayload(
          ctx,
          decoder,
          2,
          1,
          new byte[] {0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06},
          rect -> {
            assertEquals(0x03, rect.pixels().getUnsignedByte(0));
            assertEquals(0x06, rect.pixels().getUnsignedByte(3));
          });

      // 2) Packed palette (2 colors, 1bpp) for 2x1: bit7=0, bit6=1 -> 0x40
      decodeZrlePayload(
          ctx,
          decoder,
          2,
          1,
          new byte[] {0x02, 0x10, 0x20, 0x30, 0x40, 0x50, 0x60, 0x40},
          rect -> {
            assertEquals(0x30, rect.pixels().getUnsignedByte(0));
            assertEquals(0x60, rect.pixels().getUnsignedByte(3));
          });

      // 3) Plain RLE (128) for 3x1: pixel (1,2,3) run=2 (byte=1), pixel (4,5,6) run=1 (byte=0)
      decodeZrlePayload(
          ctx,
          decoder,
          3,
          1,
          new byte[] {(byte) 128, 0x01, 0x02, 0x03, 0x01, 0x04, 0x05, 0x06, 0x00},
          rect -> {
            assertEquals(0x03, rect.pixels().getUnsignedByte(0));
            assertEquals(0x03, rect.pixels().getUnsignedByte(3));
            assertEquals(0x06, rect.pixels().getUnsignedByte(6));
          });

      // 4) Palette RLE (130 => palette size 2) for 3x1:
      //    idx 0 with run flag (0x80), runLen byte=1 (len=2); idx 1 single pixel (0x01)
      decodeZrlePayload(
          ctx,
          decoder,
          3,
          1,
          new byte[] {(byte) 130, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, (byte) 0x80, 0x01, 0x01},
          rect -> {
            assertEquals(0x33, rect.pixels().getUnsignedByte(0));
            assertEquals(0x33, rect.pixels().getUnsignedByte(3));
            assertEquals(0x66, rect.pixels().getUnsignedByte(6));
          });
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void cursorRectDecoderAppliesTransparencyBitmask() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    ChannelHandlerContext ctx = channel.pipeline().firstContext();
    try {
      CursorRectDecoder decoder = new CursorRectDecoder(PixelFormat.RGB_888);
      decoder.setRect(new FrameRect(1, 2, 2, 1, Encoding.CURSOR));

      ByteBuf in = Unpooled.buffer();
      // 2 pixels BGRX
      in.writeBytes(new byte[] {0x10, 0x20, 0x30, 0x00}); // pixel 0
      in.writeBytes(new byte[] {0x40, 0x50, 0x60, 0x00}); // pixel 1
      // Bitmask: 1 byte per row -> bit7=1 (visible), bit6=0 (transparent) => 0x80
      in.writeByte(0x80);

      List<Object> out = new ArrayList<>();
      assertTrue(decoder.decode(ctx, in, out));
      CursorImageRect cursor = assertInstanceOf(CursorImageRect.class, out.get(0));
      try {
        assertEquals(1, cursor.hotspotX());
        assertEquals(2, cursor.hotspotY());
        assertEquals(0xFF302010, cursor.pixels().getInt(0));
        assertEquals(0x00000000, cursor.pixels().getInt(4));
      } finally {
        cursor.release();
        in.release();
      }

      // Windows monochrome XOR resize cursor: mask=0 with RGB=0xFFFFFF -> opaque dark pixel
      decoder.setRect(new FrameRect(8, 8, 2, 1, Encoding.CURSOR));
      ByteBuf xorIn = Unpooled.buffer();
      xorIn.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x00}); // XOR pixel
      xorIn.writeBytes(new byte[] {0x00, 0x00, 0x00, 0x00}); // transparent pixel
      xorIn.writeByte(0x00); // all mask bits 0
      out.clear();
      assertTrue(decoder.decode(ctx, xorIn, out));
      CursorImageRect xorCursor = assertInstanceOf(CursorImageRect.class, out.get(0));
      try {
        assertEquals(0xFF000000, xorCursor.pixels().getInt(0));
        assertEquals(0x00000000, xorCursor.pixels().getInt(4));
      } finally {
        xorCursor.release();
        xorIn.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void copyDesktopUnknownAnd8BppRawDecoders() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    ChannelHandlerContext ctx = channel.pipeline().firstContext();
    try {
      // CopyRect
      CopyRectDecoder copyDec = new CopyRectDecoder(PixelFormat.RGB_888);
      copyDec.setRect(new FrameRect(10, 20, 30, 40, Encoding.COPY_RECT));
      ByteBuf copyIn = Unpooled.buffer(4).writeShort(5).writeShort(6);
      List<Object> out = new ArrayList<>();
      assertTrue(copyDec.decode(ctx, copyIn, out));
      CopyImageRect copy = assertInstanceOf(CopyImageRect.class, out.get(0));
      assertEquals(5, copy.srcX());
      assertEquals(6, copy.srcY());
      assertEquals(Encoding.COPY_RECT, copy.encoding());
      copyIn.release();

      // DesktopSize
      DesktopSizeRectDecoder dsDec = new DesktopSizeRectDecoder(PixelFormat.RGB_888);
      dsDec.setRect(new FrameRect(0, 0, 1920, 1080, Encoding.DESKTOP_SIZE));
      out.clear();
      assertTrue(dsDec.decode(ctx, Unpooled.EMPTY_BUFFER, out));
      DesktopSizeRect ds = assertInstanceOf(DesktopSizeRect.class, out.get(0));
      assertEquals(1920, ds.width());
      assertEquals(1080, ds.height());

      // UnknownRect
      UnknownRectDecoder unkDec = new UnknownRectDecoder(PF_8BPP);
      unkDec.setRect(new FrameRect(0, 0, 2, 2, Encoding.UNKNOWN));
      ByteBuf unkIn = Unpooled.wrappedBuffer(new byte[] {1, 2, 3, 4});
      assertTrue(unkDec.decode(ctx, unkIn, out));
      assertEquals(0, unkIn.readableBytes());
      unkIn.release();

      // Raw 8bpp zero-copy & 32bpp BigEndian
      RawRectDecoder raw8 = new RawRectDecoder(PF_8BPP);
      raw8.setRect(new FrameRect(0, 0, 2, 1, Encoding.RAW));
      ByteBuf raw8In = Unpooled.wrappedBuffer(new byte[] {11, 22});
      out.clear();
      assertTrue(raw8.decode(ctx, raw8In, out));
      RawImageRect r8 = assertInstanceOf(RawImageRect.class, out.get(0));
      assertEquals(11, r8.pixels().readUnsignedByte());
      assertEquals(22, r8.pixels().readUnsignedByte());
      r8.release();
      raw8In.release();

      RawRectDecoder rawBe = new RawRectDecoder(PF_32_BE);
      rawBe.setRect(new FrameRect(0, 0, 1, 1, Encoding.RAW));
      ByteBuf rawBeIn = Unpooled.wrappedBuffer(new byte[] {0x12, 0x34, 0x56, 0x00});
      out.clear();
      assertTrue(rawBe.decode(ctx, rawBeIn, out));
      RawImageRect rBe = assertInstanceOf(RawImageRect.class, out.get(0));
      assertEquals(0x12, rBe.pixels().readUnsignedByte());
      assertEquals(0x34, rBe.pixels().readUnsignedByte());
      assertEquals(0x56, rBe.pixels().readUnsignedByte());
      rBe.release();
      rawBeIn.release();

      // RRE 8bpp + insufficient bytes check
      RreRectDecoder rre8 = new RreRectDecoder(PF_8BPP);
      rre8.setRect(new FrameRect(0, 0, 2, 1, Encoding.RRE));
      ByteBuf partial = Unpooled.wrappedBuffer(new byte[] {0, 0});
      assertFalse(rre8.decode(ctx, partial, out));
      partial.release();
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  private final Deflater sharedZrleDeflater = new Deflater();

  private void decodeZrlePayload(
      ChannelHandlerContext ctx,
      ZrleRectDecoder decoder,
      int w,
      int h,
      byte[] payload,
      java.util.function.Consumer<RawImageRect> verifier)
      throws Exception {
    decoder.setRect(new FrameRect(0, 0, w, h, Encoding.ZRLE));

    sharedZrleDeflater.setInput(payload);
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    byte[] chunk = new byte[256];
    int n;
    while ((n = sharedZrleDeflater.deflate(chunk, 0, chunk.length, Deflater.SYNC_FLUSH)) > 0) {
      baos.write(chunk, 0, n);
    }
    byte[] compressed = baos.toByteArray();

    ByteBuf in = Unpooled.buffer(4 + compressed.length);
    in.writeInt(compressed.length);
    in.writeBytes(compressed);

    List<Object> out = new ArrayList<>();
    assertTrue(decoder.decode(ctx, in, out));
    assertEquals(0, in.readableBytes());
    RawImageRect rect = assertInstanceOf(RawImageRect.class, out.get(0));
    try {
      verifier.accept(rect);
    } finally {
      rect.release();
      in.release();
    }
  }
}
