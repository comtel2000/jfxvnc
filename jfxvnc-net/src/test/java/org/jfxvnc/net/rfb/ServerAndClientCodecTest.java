package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.charset.StandardCharsets;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ServerEvent;
import org.jfxvnc.net.rfb.codec.decoder.BellEvent;
import org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent;
import org.jfxvnc.net.rfb.codec.decoder.FrameDecoderHandler;
import org.jfxvnc.net.rfb.codec.decoder.ServerCutTextEvent;
import org.jfxvnc.net.rfb.codec.encoder.ClientCutText;
import org.jfxvnc.net.rfb.codec.encoder.ClientCutTextEncoder;
import org.jfxvnc.net.rfb.codec.encoder.InputEventEncoder;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonEvent;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonEventEncoder;
import org.jfxvnc.net.rfb.codec.encoder.PixelFormatEncoder;
import org.jfxvnc.net.rfb.codec.encoder.PointerEvent;
import org.jfxvnc.net.rfb.codec.encoder.PointerEventEncoder;
import org.jfxvnc.net.rfb.codec.encoder.PreferedEncoding;
import org.jfxvnc.net.rfb.codec.encoder.PreferedEncodingEncoder;
import org.jfxvnc.net.rfb.render.rect.CopyImageRect;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.junit.jupiter.api.Test;

class ServerAndClientCodecTest {

  @Test
  void frameDecoderHandlerDecodesBellCutTextColourMapAndMultiRectFbu() {
    EmbeddedChannel channel = new EmbeddedChannel(new FrameDecoderHandler(PixelFormat.RGB_888));
    try {
      // 1) Bell
      assertTrue(
          channel.writeInbound(
              Unpooled.wrappedBuffer(new byte[] {(byte) ServerEvent.BELL.getType()})));
      assertInstanceOf(BellEvent.class, channel.readInbound());

      // 2) ServerCutText (sent in two fragments to test reassembly)
      byte[] textBytes = "Hello VNC".getBytes(StandardCharsets.ISO_8859_1);
      ByteBuf cutPart1 = Unpooled.buffer(8);
      cutPart1.writeByte(ServerEvent.SERVER_CUT_TEXT.getType());
      cutPart1.writeZero(3);
      cutPart1.writeInt(textBytes.length);
      channel.writeInbound(cutPart1);
      assertNull(channel.readInbound());

      channel.writeInbound(Unpooled.wrappedBuffer(textBytes));
      ServerCutTextEvent cutEvent =
          assertInstanceOf(ServerCutTextEvent.class, channel.readInbound());
      assertEquals("Hello VNC", cutEvent.text());

      // 3) SetColourMapEntries (1 color entry = 6 bytes, header = 6 bytes => 12 bytes)
      ByteBuf cmap = Unpooled.buffer(12);
      cmap.writeByte(ServerEvent.SET_COLOR_MAP_ENTRIES.getType());
      cmap.writeByte(0);
      cmap.writeShort(0); // firstColor
      cmap.writeShort(1); // numberOfColor
      cmap.writeShort(0xFFFF).writeShort(0x8000).writeShort(0x0000);
      assertTrue(channel.writeInbound(cmap));
      ColourMapEvent cmapEvent = assertInstanceOf(ColourMapEvent.class, channel.readInbound());
      assertEquals(0, cmapEvent.firstColor());
      assertEquals(1, cmapEvent.numberOfColor());
      assertEquals(0xFFFF, cmapEvent.colors().readUnsignedShort());
      assertTrue(cmapEvent.release());

      // 4) FramebufferUpdate with 2 rects: CopyRect + DesktopSize
      ByteBuf fbu = Unpooled.buffer();
      fbu.writeByte(ServerEvent.FRAMEBUFFER_UPDATE.getType());
      fbu.writeByte(0);
      fbu.writeShort(2);
      // Rect 1: CopyRect
      fbu.writeShort(10).writeShort(20).writeShort(30).writeShort(40);
      fbu.writeInt(Encoding.COPY_RECT.getType());
      fbu.writeShort(1).writeShort(2);
      // Rect 2: DesktopSize
      fbu.writeShort(0).writeShort(0).writeShort(1024).writeShort(768);
      fbu.writeInt(Encoding.DESKTOP_SIZE.getType());

      assertTrue(channel.writeInbound(fbu));
      CopyImageRect copy = assertInstanceOf(CopyImageRect.class, channel.readInbound());
      assertEquals(1, copy.srcX());
      assertEquals(2, copy.srcY());
      DesktopSizeRect ds = assertInstanceOf(DesktopSizeRect.class, channel.readInbound());
      assertEquals(1024, ds.width());
      assertEquals(768, ds.height());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void clientEncodersWriteExactRfbWireFormat() {
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new KeyButtonEventEncoder(),
            new PointerEventEncoder(),
            new ClientCutTextEncoder(),
            new PixelFormatEncoder(),
            new PreferedEncodingEncoder());
    try {
      // KeyButtonEvent
      assertTrue(channel.writeOutbound(new KeyButtonEvent(true, 0xFF0D)));
      ByteBuf keyOut = channel.readOutbound();
      assertEquals(8, keyOut.readableBytes());
      assertEquals(ClientEventType.KEY_EVENT, keyOut.readUnsignedByte());
      assertEquals(1, keyOut.readUnsignedByte());
      keyOut.skipBytes(2);
      assertEquals(0xFF0D, keyOut.readInt());
      keyOut.release();

      // PointerEvent
      assertTrue(channel.writeOutbound(new PointerEvent((byte) 1, 120, 340)));
      ByteBuf ptrOut = channel.readOutbound();
      assertEquals(6, ptrOut.readableBytes());
      assertEquals(ClientEventType.POINTER_EVENT, ptrOut.readUnsignedByte());
      assertEquals(1, ptrOut.readUnsignedByte());
      assertEquals(120, ptrOut.readUnsignedShort());
      assertEquals(340, ptrOut.readUnsignedShort());
      ptrOut.release();

      // ClientCutText
      assertTrue(channel.writeOutbound(new ClientCutText("abc")));
      ByteBuf cutOut = channel.readOutbound();
      assertEquals(11, cutOut.readableBytes());
      assertEquals(ClientEventType.CLIENT_CUT_TEXT, cutOut.readUnsignedByte());
      cutOut.skipBytes(3);
      assertEquals(3, cutOut.readInt());
      assertEquals("abc", cutOut.readCharSequence(3, StandardCharsets.ISO_8859_1).toString());
      cutOut.release();

      // PixelFormatEncoder (removes itself after encoding)
      assertTrue(channel.writeOutbound(PixelFormat.RGB_565));
      ByteBuf pfOut = channel.readOutbound();
      assertEquals(20, pfOut.readableBytes());
      assertEquals(ClientEventType.SET_PIXEL_FORMAT, pfOut.readUnsignedByte());
      pfOut.skipBytes(3);
      assertEquals(16, pfOut.readUnsignedByte());
      assertEquals(16, pfOut.readUnsignedByte());
      pfOut.release();
      assertNull(channel.pipeline().get(PixelFormatEncoder.class));

      // PreferedEncodingEncoder (removes itself after encoding)
      assertTrue(
          channel.writeOutbound(
              new PreferedEncoding(new Encoding[] {Encoding.ZRLE, Encoding.RAW})));
      ByteBuf encOut = channel.readOutbound();
      assertEquals(12, encOut.readableBytes());
      assertEquals(ClientEventType.SET_ENCODINGS, encOut.readUnsignedByte());
      encOut.skipBytes(1);
      assertEquals(2, encOut.readUnsignedShort());
      assertEquals(Encoding.ZRLE.getType(), encOut.readInt());
      assertEquals(Encoding.RAW.getType(), encOut.readInt());
      encOut.release();
      assertNull(channel.pipeline().get(PreferedEncodingEncoder.class));
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void unifiedSharableInputEventEncoderHandlesAllSealedInputEvents() {
    EmbeddedChannel channel = new EmbeddedChannel(InputEventEncoder.INSTANCE);
    try {
      assertTrue(channel.writeOutbound(new KeyButtonEvent(false, 0xFF1B)));
      ByteBuf keyOut = channel.readOutbound();
      assertEquals(ClientEventType.KEY_EVENT, keyOut.readUnsignedByte());
      assertEquals(0, keyOut.readUnsignedByte());
      keyOut.skipBytes(2);
      assertEquals(0xFF1B, keyOut.readInt());
      keyOut.release();

      assertTrue(channel.writeOutbound(new PointerEvent((byte) 4, 50, 75)));
      ByteBuf ptrOut = channel.readOutbound();
      assertEquals(ClientEventType.POINTER_EVENT, ptrOut.readUnsignedByte());
      assertEquals(4, ptrOut.readUnsignedByte());
      assertEquals(50, ptrOut.readUnsignedShort());
      assertEquals(75, ptrOut.readUnsignedShort());
      ptrOut.release();

      assertTrue(channel.writeOutbound(new ClientCutText("hi")));
      ByteBuf cutOut = channel.readOutbound();
      assertEquals(ClientEventType.CLIENT_CUT_TEXT, cutOut.readUnsignedByte());
      cutOut.skipBytes(3);
      assertEquals(2, cutOut.readInt());
      assertEquals("hi", cutOut.readCharSequence(2, StandardCharsets.ISO_8859_1).toString());
      cutOut.release();
    } finally {
      channel.finishAndReleaseAll();
    }
  }
}
