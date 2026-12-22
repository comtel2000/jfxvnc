package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.ExtendedClipboard;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolHandler;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.ServerEvent;
import org.jfxvnc.net.rfb.codec.decoder.FrameDecoderHandler;
import org.jfxvnc.net.rfb.codec.decoder.ServerCutTextEvent;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.decoder.rect.ExtendedDesktopSizeRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.FrameRect;
import org.jfxvnc.net.rfb.codec.encoder.ExtendedClientCutText;
import org.jfxvnc.net.rfb.codec.encoder.InputEventEncoder;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.encoder.SetDesktopSizeEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityTypesEvent;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.codec.security.vencrypt.VeNCryptDecoder;
import org.jfxvnc.net.rfb.codec.security.vencrypt.VeNCryptEncoder;
import org.jfxvnc.net.rfb.codec.security.vencrypt.VeNCryptSecurityMessage;
import org.jfxvnc.net.rfb.codec.security.vencrypt.VeNCryptSubType;
import org.jfxvnc.net.rfb.render.DefaultProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderCallback;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.junit.jupiter.api.Test;

class ProtocolExtensionsTest {

  @Test
  void credentialSuppliersResolveLazilyWhenStaticValueMissing() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    AtomicBoolean pwdCalled = new AtomicBoolean(false);
    AtomicBoolean userCalled = new AtomicBoolean(false);

    cfg.setPasswordSupplier(() -> {
      pwdCalled.set(true);
      return "secret-from-supplier";
    });
    cfg.setUsernameSupplier(() -> {
      userCalled.set(true);
      return "alice";
    });

    assertEquals("secret-from-supplier", cfg.resolvePassword());
    assertEquals("alice", cfg.resolveUsername());
    assertTrue(pwdCalled.get());
    assertTrue(userCalled.get());

    // Static values take precedence over String suppliers
    pwdCalled.set(false);
    cfg.setPassword("static-pwd");
    assertEquals("static-pwd", cfg.resolvePassword());
    assertEquals(false, pwdCalled.get());

    // char[] passwordProvider takes precedence over static String password
    cfg.setPasswordProvider(() -> "char-secret".toCharArray());
    assertArrayEquals("char-secret".toCharArray(), cfg.resolvePasswordChars());
    assertEquals("char-secret", cfg.resolvePassword());
  }

  @Test
  void autoSecurityNegotiationSelectsStrongestMutuallySupportedType() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setSecurity(SecurityType.AUTO);

    AtomicReference<ProtocolState> lastState = new AtomicReference<>();
    EmbeddedChannel channel =
        new EmbeddedChannel(new ProtocolHandler(recordingRender(lastState), cfg));
    try {
      // Server offers only NONE -> AUTO picks NONE and writes byte 1
      channel.writeInbound(new SecurityTypesEvent(true, SecurityType.NONE));
      ByteBuf out = channel.readOutbound();
      assertNotNull(out);
      try {
        assertEquals(SecurityType.NONE.getType(), out.readByte());
      } finally {
        out.release();
      }
      assertEquals(ProtocolState.SECURITY_COMPLETE, lastState.get());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void veNCryptPlainHandshakeNegotiatesAndEncodesUtf8Credentials() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setUsernameSupplier(() -> "jürgen");
    cfg.setPasswordSupplier(() -> "päßwörd");

    EmbeddedChannel channel = new EmbeddedChannel(new VeNCryptDecoder(), new VeNCryptEncoder());
    try {
      // 1. Server sends VeNCrypt 0.2
      channel.writeInbound(Unpooled.wrappedBuffer(new byte[] {0, 2}));
      ByteBuf verResp = channel.readOutbound();
      try {
        assertEquals(0, verResp.readByte());
        assertEquals(2, verResp.readByte());
      } finally {
        verResp.release();
      }

      // 2. Server sends status=0 (OK) + 1 subtype: PLAIN (256)
      ByteBuf subTypes = Unpooled.buffer(6);
      subTypes.writeByte(0).writeByte(1).writeInt(VeNCryptSubType.PLAIN.getCode());
      channel.writeInbound(subTypes);

      ByteBuf subChoice = channel.readOutbound();
      try {
        assertEquals(VeNCryptSubType.PLAIN.getCode(), subChoice.readInt());
      } finally {
        subChoice.release();
      }

      VeNCryptSecurityMessage msg =
          assertInstanceOf(VeNCryptSecurityMessage.class, channel.readInbound());
      assertEquals(VeNCryptSubType.PLAIN, msg.getSubType());
      msg.setCredentials(cfg);

      // 3. Encode credentials via VeNCryptEncoder
      channel.writeOutbound(msg);
      ByteBuf credBuf = channel.readOutbound();
      try {
        int uLen = credBuf.readInt();
        int pLen = credBuf.readInt();
        byte[] uBytes = new byte[uLen];
        byte[] pBytes = new byte[pLen];
        credBuf.readBytes(uBytes);
        credBuf.readBytes(pBytes);
        assertEquals("jürgen", new String(uBytes, StandardCharsets.UTF_8));
        assertEquals("päßwörd", new String(pBytes, StandardCharsets.UTF_8));
      } finally {
        credBuf.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void extendedClipboardRoundTripsUtf8TextWithZlib() throws Exception {
    String unicode = "Hallo Welt — Grüße 🚀 日本語";
    ByteBuf wire = Unpooled.buffer();
    try {
      ExtendedClipboard.writeProvideText(wire, unicode);

      EmbeddedChannel channel = new EmbeddedChannel(new FrameDecoderHandler(PixelFormat.RGB_888));
      try {
        // 1. Server sends CAPS -> client replies with CAPS
        ByteBuf serverCaps = Unpooled.buffer(16);
        serverCaps.writeByte(ServerEvent.SERVER_CUT_TEXT.getType());
        serverCaps.writeZero(3);
        serverCaps.writeInt(-8);
        serverCaps.writeInt(ExtendedClipboard.FORMAT_TEXT | ExtendedClipboard.ACTION_CAPS);
        serverCaps.writeInt(1024 * 1024);
        channel.writeInbound(serverCaps);

        ByteBuf clientCaps = channel.readOutbound();
        assertNotNull(clientCaps);
        try {
          assertEquals(ClientEventType.CLIENT_CUT_TEXT, clientCaps.readUnsignedByte());
          clientCaps.skipBytes(3);
          assertEquals(-8, clientCaps.readInt());
          assertTrue((clientCaps.readInt() & ExtendedClipboard.ACTION_CAPS) != 0);
        } finally {
          clientCaps.release();
        }

        // 2. Server sends PROVIDE UTF-8 text (replace message type 6 -> 3 for ServerCutText)
        wire.setByte(0, ServerEvent.SERVER_CUT_TEXT.getType());
        channel.writeInbound(wire.retainedDuplicate());

        ServerCutTextEvent evt = assertInstanceOf(ServerCutTextEvent.class, channel.readInbound());
        assertEquals(unicode, evt.text());
      } finally {
        channel.finishAndReleaseAll();
      }
    } finally {
      wire.release();
    }
  }

  @Test
  void extendedClientCutTextAndSetDesktopSizeEncodeCorrectWireFormat() {
    EmbeddedChannel channel = new EmbeddedChannel(InputEventEncoder.INSTANCE);
    try {
      channel.writeOutbound(new ExtendedClientCutText("äöü"));
      ByteBuf clip = channel.readOutbound();
      try {
        assertEquals(ClientEventType.CLIENT_CUT_TEXT, clip.readUnsignedByte());
        clip.skipBytes(3);
        int negLen = clip.readInt();
        assertTrue(negLen < 0);
        assertEquals(
            ExtendedClipboard.FORMAT_TEXT | ExtendedClipboard.ACTION_PROVIDE, clip.readInt());
      } finally {
        clip.release();
      }

      channel.writeOutbound(new SetDesktopSizeEvent(1920, 1080, 7, 0));
      ByteBuf resize = channel.readOutbound();
      try {
        assertEquals(24, resize.readableBytes());
        assertEquals(ClientEventType.PO_SET_DESKTOP_SIZE, resize.readUnsignedByte());
        resize.skipBytes(1);
        assertEquals(1920, resize.readUnsignedShort());
        assertEquals(1080, resize.readUnsignedShort());
        assertEquals(1, resize.readUnsignedByte());
        resize.skipBytes(1);
        assertEquals(7, resize.readInt()); // screenId
        assertEquals(0, resize.readUnsignedShort()); // x
        assertEquals(0, resize.readUnsignedShort()); // y
        assertEquals(1920, resize.readUnsignedShort());
        assertEquals(1080, resize.readUnsignedShort());
        assertEquals(0, resize.readInt()); // flags
      } finally {
        resize.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void extendedDesktopSizeDecoderEmitsDesktopSizeRect() {
    ExtendedDesktopSizeRectDecoder decoder = new ExtendedDesktopSizeRectDecoder();
    decoder.setRect(new FrameRect(0, 0, 2560, 1440, Encoding.EXTENDED_DESKTOP_SIZE));

    ByteBuf payload = Unpooled.buffer(4 + 16);
    payload.writeByte(1).writeZero(3); // 1 screen + padding
    payload.writeInt(42).writeShort(0).writeShort(0).writeShort(2560).writeShort(1440).writeInt(0);

    List<Object> out = new ArrayList<>();
    try {
      assertTrue(decoder.decode(null, payload, out));
      assertEquals(0, payload.readableBytes());
      DesktopSizeRect rect = assertInstanceOf(DesktopSizeRect.class, out.get(0));
      assertEquals(2560, rect.width());
      assertEquals(1440, rect.height());
    } finally {
      payload.release();
    }
  }

  private static RenderProtocol recordingRender(AtomicReference<ProtocolState> lastState) {
    return new RenderProtocol() {
      @Override
      public void render(ImageRect rect) {
        rect.release();
      }

      @Override
      public void renderComplete(RenderCallback callback) {}

      @Override
      public void eventReceived(ServerDecoderEvent event) {}

      @Override
      public void exceptionCaught(Throwable t) {}

      @Override
      public void stateChanged(ProtocolState state) {
        lastState.set(state);
      }

      @Override
      public void registerInputEventListener(InputEventListener listener) {}
    };
  }
}
