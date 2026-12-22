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

  @Test
  void desktopNamePseudoEncodingEmitsDesktopNameEvent() {
    var decoder = new org.jfxvnc.net.rfb.codec.decoder.FrameDecoderHandler(PixelFormat.RGB_888);
    EmbeddedChannel channel = new EmbeddedChannel(decoder);
    try {
      byte[] nameBytes = "macOS Desktop — Ümlaut".getBytes(StandardCharsets.UTF_8);
      ByteBuf fbu = Unpooled.buffer(4 + 12 + 4 + nameBytes.length);
      fbu.writeByte(0).writeByte(0).writeShort(1); // FBU, 1 rect
      fbu.writeShort(0).writeShort(0).writeShort(0).writeShort(0);
      fbu.writeInt(Encoding.DESKTOP_NAME.getType());
      fbu.writeInt(nameBytes.length).writeBytes(nameBytes);

      channel.writeInbound(fbu);
      var evt =
          assertInstanceOf(
              org.jfxvnc.net.rfb.codec.decoder.DesktopNameEvent.class, channel.readInbound());
      assertEquals("macOS Desktop — Ümlaut", evt.name());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void cursorWithAlphaUnpremultipliesRgbaIntoArgb32() {
    var decoder = new org.jfxvnc.net.rfb.codec.decoder.FrameDecoderHandler(PixelFormat.RGB_888);
    EmbeddedChannel channel = new EmbeddedChannel(decoder);
    try {
      // 2x1 cursor: pixel 0 transparent (0,0,0,0), pixel 1 semi-transparent red (64,0,0,128)
      ByteBuf fbu = Unpooled.buffer(4 + 12 + 4 + 8);
      fbu.writeByte(0).writeByte(0).writeShort(1); // FBU, 1 rect
      fbu.writeShort(3).writeShort(4).writeShort(2).writeShort(1); // hotspot (3,4), 2x1
      fbu.writeInt(Encoding.CURSOR_WITH_ALPHA.getType());
      fbu.writeInt(Encoding.RAW.getType());
      fbu.writeByte(0).writeByte(0).writeByte(0).writeByte(0); // transparent
      fbu.writeByte(64).writeByte(0).writeByte(0).writeByte(128); // premul red @ 50% alpha

      channel.writeInbound(fbu);
      var cursor =
          assertInstanceOf(
              org.jfxvnc.net.rfb.render.rect.CursorImageRect.class, channel.readInbound());
      try {
        assertEquals(3, cursor.hotspotX());
        assertEquals(4, cursor.hotspotY());
        assertEquals(2, cursor.width());
        assertEquals(1, cursor.height());
        assertEquals(0, cursor.pixels().getInt(0));
        int argb = cursor.pixels().getInt(4);
        assertEquals(128, (argb >>> 24) & 0xFF);
        assertEquals(127, (argb >>> 16) & 0xFF);
        assertEquals(0, (argb >>> 8) & 0xFF);
        assertEquals(0, argb & 0xFF);
      } finally {
        cursor.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void qemuExtendedKeyEventEncodesAndDetectsSupport() {
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new org.jfxvnc.net.rfb.codec.decoder.FrameDecoderHandler(PixelFormat.RGB_888),
            InputEventEncoder.INSTANCE);
    try {
      // Encode QEMU Extended Key Event: down=true, keysym='a' (0x61), XT scancode=0x1E
      channel.writeOutbound(
          new org.jfxvnc.net.rfb.codec.encoder.QemuExtendedKeyEvent(true, 0x0061, 0x001E));
      ByteBuf encoded = channel.readOutbound();
      try {
        assertEquals(12, encoded.readableBytes());
        assertEquals(255, encoded.readUnsignedByte()); // QEMU client message
        assertEquals(0, encoded.readUnsignedByte()); // extended key submessage
        assertEquals(1, encoded.readUnsignedShort()); // down=1
        assertEquals(0x0061, encoded.readInt()); // keysym
        assertEquals(0x001E, encoded.readInt()); // XT keycode
      } finally {
        encoded.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void appleDhEncryptsAndDecryptsCredentialsRoundTrip() throws Exception {
    // Use a 128-byte prime & server DH keypair
    byte[] primeBytes = new byte[128];
    java.math.BigInteger prime =
        java.math.BigInteger.probablePrime(1024, new java.security.SecureRandom());
    byte[] pRaw = prime.toByteArray();
    System.arraycopy(pRaw, pRaw.length - 128, primeBytes, 0, 128);

    int generator = 2;
    java.math.BigInteger serverPriv =
        new java.math.BigInteger(512, new java.security.SecureRandom());
    java.math.BigInteger serverPub =
        java.math.BigInteger.valueOf(generator).modPow(serverPriv, prime);
    byte[] serverPubBytes = new byte[128];
    byte[] spRaw = serverPub.toByteArray();
    int copyLen = Math.min(spRaw.length, 128);
    System.arraycopy(spRaw, spRaw.length - copyLen, serverPubBytes, 128 - copyLen, copyLen);

    byte[] response =
        org.jfxvnc.net.rfb.codec.security.ard.AppleDhSecurityEncoder.encryptCredentials(
            generator, 128, primeBytes, serverPubBytes, "macuser", "s3cr3t!".toCharArray());
    assertEquals(256, response.length);

    byte[] ciphertext = java.util.Arrays.copyOfRange(response, 0, 128);
    byte[] clientPubBytes = java.util.Arrays.copyOfRange(response, 128, 256);

    // Server derives the same shared secret & AES-128-ECB key
    java.math.BigInteger clientPub = new java.math.BigInteger(1, clientPubBytes);
    java.math.BigInteger shared = clientPub.modPow(serverPriv, prime);
    byte[] sharedPadded = new byte[128];
    byte[] sRaw = shared.toByteArray();
    int sCopy = Math.min(sRaw.length, 128);
    System.arraycopy(sRaw, sRaw.length - sCopy, sharedPadded, 128 - sCopy, sCopy);

    byte[] aesKey = java.security.MessageDigest.getInstance("MD5").digest(sharedPadded);
    javax.crypto.Cipher dec = javax.crypto.Cipher.getInstance("AES/ECB/NoPadding");
    dec.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(aesKey, "AES"));
    byte[] plain = dec.doFinal(ciphertext);

    // Verify NUL-terminated username in [0..63] and password in [64..127]
    int uEnd = 0;
    while (uEnd < 64 && plain[uEnd] != 0) uEnd++;
    int pEnd = 64;
    while (pEnd < 128 && plain[pEnd] != 0) pEnd++;
    assertEquals("macuser", new String(plain, 0, uEnd, StandardCharsets.UTF_8));
    assertEquals("s3cr3t!", new String(plain, 64, pEnd - 64, StandardCharsets.UTF_8));
  }

  @Test
  void vncConnectionInitHandlerHookCanBeOverriddenForProxyInjection() {
    var hookCalled = new AtomicBoolean(false);
    var customHandler = new io.netty.channel.ChannelInboundHandlerAdapter();
    try (var con =
        new org.jfxvnc.net.rfb.VncConnection() {
          @Override
          protected io.netty.channel.ChannelHandler initHandler() {
            hookCalled.set(true);
            assertNotNull(getRenderProtocol());
            return customHandler;
          }
        }) {
      con.getConfiguration().setHost("127.0.0.1");
      con.getConfiguration().setPort(1);
      con.setRenderProtocol(recordingRender(new AtomicReference<>()));
      var future = con.connect();
      assertTrue(hookCalled.get(), "connect() should invoke overridable initHandler() hook");
      future.handle((c, ex) -> null).join();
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
