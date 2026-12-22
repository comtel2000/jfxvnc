package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.SslHandler;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.TrustManagerFactory;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.ExtendedClipboard;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolHandshakeHandler;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.ServerEvent;
import org.jfxvnc.net.rfb.codec.decoder.ExtendedClipboardRequestEvent;
import org.jfxvnc.net.rfb.codec.decoder.ExtendedDesktopSizeEvent;
import org.jfxvnc.net.rfb.codec.decoder.FrameDecoderHandler;
import org.jfxvnc.net.rfb.codec.decoder.PointerPosEvent;
import org.jfxvnc.net.rfb.codec.decoder.QemuLedStateEvent;
import org.jfxvnc.net.rfb.codec.decoder.QemuPointerMotionChangeEvent;
import org.jfxvnc.net.rfb.codec.decoder.XvpEvent;
import org.jfxvnc.net.rfb.codec.decoder.rect.ExtendedDesktopSizeRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.FrameRect;
import org.jfxvnc.net.rfb.codec.encoder.InputEventEncoder;
import org.jfxvnc.net.rfb.codec.encoder.XvpClientEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityTypesEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.ServerInitEvent;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.codec.security.TlsContextSupport;
import org.jfxvnc.net.rfb.codec.security.tls.TlsSecurityDecoder;
import org.jfxvnc.net.rfb.codec.security.tls.TlsSecurityEncoder;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.SecurityException;
import org.jfxvnc.net.rfb.render.DefaultProtocolConfiguration;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RfbProtoAdditionsTest {

  @Test
  void rfb37HandshakeWithNoneSkipsSecurityResult() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setVersion(ProtocolVersion.RFB_3_7);
    cfg.setSecurity(SecurityType.NONE);

    List<ProtocolState> states = new ArrayList<>();
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new ProtocolHandshakeHandler(cfg),
            new ChannelInboundHandlerAdapter() {
              @Override
              public void userEventTriggered(ChannelHandlerContext ctx, Object evt) {
                if (evt instanceof ProtocolState state) {
                  states.add(state);
                }
              }
            });
    try {
      channel.writeInbound(Unpooled.wrappedBuffer(ProtocolVersion.RFB_3_7.getBytes()));
      ByteBuf clientVer = channel.readOutbound();
      assertEquals("RFB 003.007\n", clientVer.toString(StandardCharsets.US_ASCII));
      clientVer.release();

      channel.writeInbound(
          Unpooled.wrappedBuffer(new byte[] {1, (byte) SecurityType.NONE.getType()}));
      ByteBuf chosen = channel.readOutbound();
      assertEquals(SecurityType.NONE.getType(), chosen.readUnsignedByte());
      chosen.release();

      // RFB 3.7 skips SecurityResult for NONE and sends ClientInit (shared flag) immediately
      ByteBuf shared = channel.readOutbound();
      assertNotNull(shared);
      assertEquals(1, shared.readUnsignedByte());
      shared.release();

      channel.writeInbound(buildServerInit(800, 600, "Rfb37None"));
      ServerInitEvent init = assertInstanceOf(ServerInitEvent.class, channel.readInbound());
      assertEquals(800, init.frameBufferWidth());
      assertEquals(600, init.frameBufferHeight());
      assertEquals("Rfb37None", init.serverName());
      assertTrue(states.contains(ProtocolState.HANDSHAKE_COMPLETE));
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void rfb37VncAuthFailureHasNoReasonString() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setVersion(ProtocolVersion.RFB_3_7);
    cfg.setSecurity(SecurityType.VNC_Auth);
    cfg.setPassword("secret");

    AtomicReference<Throwable> error = new AtomicReference<>();
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new ProtocolHandshakeHandler(cfg),
            new ChannelInboundHandlerAdapter() {
              @Override
              public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                error.set(cause);
              }
            });
    try {
      channel.writeInbound(Unpooled.wrappedBuffer(ProtocolVersion.RFB_3_7.getBytes()));
      channel.readOutbound(); // client version
      channel.writeInbound(
          Unpooled.wrappedBuffer(new byte[] {1, (byte) SecurityType.VNC_Auth.getType()}));
      channel.readOutbound(); // chosen security
      channel.writeInbound(Unpooled.wrappedBuffer(new byte[16])); // challenge
      channel.readOutbound(); // encrypted response
      channel.writeInbound(Unpooled.buffer(4).writeInt(1)); // failed (no reason string in 3.7)

      assertInstanceOf(SecurityException.class, error.get());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void rfb33ConnectionFailureReadsReasonString() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setVersion(ProtocolVersion.RFB_3_3);

    AtomicReference<Throwable> error = new AtomicReference<>();
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new ProtocolHandshakeHandler(cfg),
            new ChannelInboundHandlerAdapter() {
              @Override
              public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                error.set(cause);
              }
            });
    try {
      channel.writeInbound(Unpooled.wrappedBuffer(ProtocolVersion.RFB_3_3.getBytes()));
      channel.readOutbound(); // client version

      byte[] reason = "Too many failures".getBytes(StandardCharsets.US_ASCII);
      ByteBuf fail = Unpooled.buffer(8 + reason.length);
      fail.writeInt(0).writeInt(reason.length).writeBytes(reason);
      channel.writeInbound(fail);

      ProtocolException ex = assertInstanceOf(ProtocolException.class, error.get());
      assertTrue(ex.getMessage().contains("Too many failures"));
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void tlsSecurityDecoderInstallsSslHandlerAndEmitsInnerSecurityTypes() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setHost("localhost");
    cfg.setPort(5900);

    EmbeddedChannel channel =
        new EmbeddedChannel(new TlsSecurityEncoder(), new TlsSecurityDecoder(cfg));
    try {
      assertNotNull(channel.pipeline().get(SslHandler.class));
      // Build inner security types packet directly into the decoder by removing SslHandler first
      // (simulates decrypted TLS payload without performing a network handshake).
      channel.pipeline().remove(SslHandler.class);
      channel.writeInbound(
          Unpooled.wrappedBuffer(
              new byte[] {
                2, (byte) SecurityType.VNC_Auth.getType(), (byte) SecurityType.NONE.getType()
              }));

      SecurityTypesEvent evt = assertInstanceOf(SecurityTypesEvent.class, channel.readInbound());
      assertEquals(2, evt.securityTypes().length);
      assertEquals(SecurityType.VNC_Auth, evt.securityTypes()[0]);
      assertEquals(SecurityType.NONE, evt.securityTypes()[1]);
      assertEquals(null, channel.pipeline().get(TlsSecurityDecoder.class));
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void tlsContextSupportBuildsVerifiedContextWhenEnabled() throws Exception {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setVerifyTlsCertificate(true);
    assertNotNull(TlsContextSupport.buildClientSslContext(cfg));
  }

  @Test
  void tlsLoopbackHandshakeEnforcesCertificateVerification(@TempDir Path tempDir) throws Exception {
    Path keystorePath = tempDir.resolve("test-server.p12");
    char[] storePass = "changeit".toCharArray();
    generateSelfSignedKeystore(keystorePath, new String(storePass));

    KeyStore serverKs = KeyStore.getInstance("PKCS12");
    try (InputStream in = Files.newInputStream(keystorePath)) {
      serverKs.load(in, storePass);
    }
    KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    kmf.init(serverKs, storePass);

    SslContext serverSsl = SslContextBuilder.forServer(kmf).build();
    EventLoopGroup group = new NioEventLoopGroup(2);
    Channel serverChannel = null;
    try {
      serverChannel =
          new ServerBootstrap()
              .group(group)
              .channel(NioServerSocketChannel.class)
              .childHandler(
                  new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                      ch.pipeline().addLast(serverSsl.newHandler(ch.alloc()));
                    }
                  })
              .bind("127.0.0.1", 0)
              .sync()
              .channel();
      int port = ((InetSocketAddress) serverChannel.localAddress()).getPort();

      // 1. Strict verification with default CA store must reject the self-signed cert
      DefaultProtocolConfiguration strictCfg = new DefaultProtocolConfiguration();
      strictCfg.setHost("127.0.0.1");
      strictCfg.setPort(port);
      strictCfg.setVerifyTlsCertificate(true);
      Throwable strictError = null;
      try {
        performTlsHandshake(group, port, strictCfg);
      } catch (Throwable t) {
        strictError = t;
      }
      assertNotNull(strictError, "Expected untrusted self-signed certificate to be rejected");
      assertTrue(
          hasCause(strictError, SSLHandshakeException.class),
          "Expected SSLHandshakeException, got: " + strictError);

      // 2. Custom TrustManagerFactory trusting the server cert must succeed
      KeyStore trustKs = KeyStore.getInstance("PKCS12");
      trustKs.load(null, null);
      trustKs.setCertificateEntry("test-server", serverKs.getCertificate("test-server"));
      TrustManagerFactory tmf =
          TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      tmf.init(trustKs);

      DefaultProtocolConfiguration pinnedCfg = new DefaultProtocolConfiguration();
      pinnedCfg.setHost("127.0.0.1");
      pinnedCfg.setPort(port);
      pinnedCfg.setVerifyTlsCertificate(true);
      pinnedCfg.setTrustManagerFactory(tmf);
      performTlsHandshake(group, port, pinnedCfg);

      // 3. Default insecure mode (verifyTlsCertificate = false) must accept self-signed cert
      DefaultProtocolConfiguration insecureCfg = new DefaultProtocolConfiguration();
      insecureCfg.setHost("127.0.0.1");
      insecureCfg.setPort(port);
      insecureCfg.setVerifyTlsCertificate(false);
      performTlsHandshake(group, port, insecureCfg);
    } finally {
      if (serverChannel != null) {
        serverChannel.close().syncUninterruptibly();
      }
      group.shutdownGracefully(0, 1, TimeUnit.SECONDS).syncUninterruptibly();
    }
  }

  private static void generateSelfSignedKeystore(Path target, String password) throws Exception {
    Path keytool = Path.of(System.getProperty("java.home"), "bin", "keytool");
    Process process =
        new ProcessBuilder(
                keytool.toString(),
                "-genkeypair",
                "-alias",
                "test-server",
                "-keyalg",
                "RSA",
                "-keysize",
                "2048",
                "-validity",
                "1",
                "-storetype",
                "PKCS12",
                "-keystore",
                target.toString(),
                "-storepass",
                password,
                "-keypass",
                password,
                "-dname",
                "CN=127.0.0.1",
                "-ext",
                "SAN=IP:127.0.0.1")
            .redirectErrorStream(true)
            .start();
    if (!process.waitFor(15, TimeUnit.SECONDS) || process.exitValue() != 0) {
      throw new IllegalStateException("keytool failed with exit code " + process.exitValue());
    }
  }

  private static void performTlsHandshake(
      EventLoopGroup group, int port, DefaultProtocolConfiguration cfg) throws Exception {
    AtomicReference<SslHandler> sslRef = new AtomicReference<>();
    Channel client =
        new Bootstrap()
            .group(group)
            .channel(NioSocketChannel.class)
            .handler(
                new ChannelInitializer<SocketChannel>() {
                  @Override
                  protected void initChannel(SocketChannel ch) {
                    ch.pipeline()
                        .addLast(
                            new ChannelInboundHandlerAdapter() {
                              @Override
                              public void handlerAdded(ChannelHandlerContext ctx) throws Exception {
                                SslHandler handler =
                                    TlsContextSupport.newClientSslHandler(ctx, cfg);
                                sslRef.set(handler);
                                ctx.pipeline().addFirst("client-ssl", handler);
                                ctx.pipeline().remove(this);
                              }
                            });
                  }
                })
            .connect("127.0.0.1", port)
            .sync()
            .channel();
    try {
      sslRef.get().handshakeFuture().get(5, TimeUnit.SECONDS);
    } catch (ExecutionException ex) {
      if (ex.getCause() instanceof Exception cause) {
        throw cause;
      }
      throw ex;
    } finally {
      client.close().syncUninterruptibly();
    }
  }

  private static boolean hasCause(Throwable t, Class<? extends Throwable> type) {
    Throwable cur = t;
    while (cur != null) {
      if (type.isInstance(cur)) {
        return true;
      }
      cur = cur.getCause();
    }
    return false;
  }

  @Test
  void qemuLedStateAndPointerMotionAndPointerPosDecode() {
    EmbeddedChannel channel = new EmbeddedChannel(new FrameDecoderHandler(PixelFormat.RGB_888));
    try {
      ByteBuf fbu = Unpooled.buffer();
      fbu.writeByte(0).writeByte(0).writeShort(3);

      // 1. QEMU LED State (NumLock + CapsLock = 0b110 = 6)
      fbu.writeShort(0).writeShort(0).writeShort(0).writeShort(0);
      fbu.writeInt(Encoding.QEMU_LED_STATE.getType());
      fbu.writeByte(QemuLedStateEvent.NUM_LOCK | QemuLedStateEvent.CAPS_LOCK);

      // 2. QEMU Pointer Motion Change (relative: x=1)
      fbu.writeShort(1).writeShort(0).writeShort(0).writeShort(0);
      fbu.writeInt(Encoding.QEMU_POINTER_MOTION_CHANGE.getType());

      // 3. PointerPos (x=120, y=340)
      fbu.writeShort(120).writeShort(340).writeShort(0).writeShort(0);
      fbu.writeInt(Encoding.POINTER_POS.getType());

      channel.writeInbound(fbu);

      QemuLedStateEvent led = assertInstanceOf(QemuLedStateEvent.class, channel.readInbound());
      assertFalse(led.isScrollLock());
      assertTrue(led.isNumLock());
      assertTrue(led.isCapsLock());

      QemuPointerMotionChangeEvent motion =
          assertInstanceOf(QemuPointerMotionChangeEvent.class, channel.readInbound());
      assertTrue(motion.relative());

      PointerPosEvent pos = assertInstanceOf(PointerPosEvent.class, channel.readInbound());
      assertEquals(120, pos.x());
      assertEquals(340, pos.y());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void xCursorDecodesTwoColorBitmapWithMaskIntoArgb32() {
    EmbeddedChannel channel = new EmbeddedChannel(new FrameDecoderHandler(PixelFormat.RGB_888));
    try {
      // 2x1 cursor: pixel 0 = transparent (mask=0), pixel 1 = opaque foreground (mask=1, img=1)
      ByteBuf fbu = Unpooled.buffer();
      fbu.writeByte(0).writeByte(0).writeShort(1);
      fbu.writeShort(1).writeShort(0).writeShort(2).writeShort(1); // hotspot (1,0), 2x1
      fbu.writeInt(Encoding.X_CURSOR.getType());
      // foreground RGB (red), background RGB (blue)
      fbu.writeByte(255).writeByte(0).writeByte(0);
      fbu.writeByte(0).writeByte(0).writeByte(255);
      fbu.writeByte(0b0100_0000); // image bitmap: pixel 0=bg, pixel 1=fg
      fbu.writeByte(0b0100_0000); // mask bitmap: pixel 0=transparent, pixel 1=opaque

      channel.writeInbound(fbu);

      CursorImageRect cursor = assertInstanceOf(CursorImageRect.class, channel.readInbound());
      try {
        assertEquals(2, cursor.width());
        assertEquals(1, cursor.height());
        assertEquals(0x00000000, cursor.pixels().getInt(0));
        assertEquals(0xFFFF0000, cursor.pixels().getInt(4));
      } finally {
        cursor.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void extendedDesktopSizePreservesScreensAndStatusCode() {
    ExtendedDesktopSizeRectDecoder decoder = new ExtendedDesktopSizeRectDecoder();
    decoder.setRect(
        new FrameRect(
            ExtendedDesktopSizeEvent.REASON_CLIENT_REQUEST,
            ExtendedDesktopSizeEvent.STATUS_PROHIBITED,
            1920,
            1080,
            Encoding.EXTENDED_DESKTOP_SIZE));

    ByteBuf payload = Unpooled.buffer(4 + 16);
    payload.writeByte(1).writeZero(3);
    payload.writeInt(7).writeShort(0).writeShort(0).writeShort(1920).writeShort(1080).writeInt(0);

    List<Object> out = new ArrayList<>();
    try {
      assertTrue(decoder.decode(null, payload, out));
      ExtendedDesktopSizeEvent evt = assertInstanceOf(ExtendedDesktopSizeEvent.class, out.get(0));
      assertEquals(ExtendedDesktopSizeEvent.REASON_CLIENT_REQUEST, evt.reason());
      assertEquals(ExtendedDesktopSizeEvent.STATUS_PROHIBITED, evt.status());
      assertFalse(evt.isSuccess());
      assertEquals(1, evt.screens().size());
      assertEquals(7, evt.screens().get(0).id());
      // Rejected resize must not emit DesktopSizeRect
      assertEquals(1, out.size());
    } finally {
      payload.release();
    }

    // Accepted resize emits both ExtendedDesktopSizeEvent and DesktopSizeRect
    decoder.setRect(
        new FrameRect(
            ExtendedDesktopSizeEvent.REASON_CLIENT_REQUEST,
            ExtendedDesktopSizeEvent.STATUS_NO_ERROR,
            1920,
            1080,
            Encoding.EXTENDED_DESKTOP_SIZE));
    ByteBuf okPayload = Unpooled.buffer(4 + 16);
    okPayload.writeByte(1).writeZero(3);
    okPayload.writeInt(7).writeShort(0).writeShort(0).writeShort(1920).writeShort(1080).writeInt(0);
    List<Object> okOut = new ArrayList<>();
    try {
      assertTrue(decoder.decode(null, okPayload, okOut));
      assertEquals(2, okOut.size());
      assertInstanceOf(DesktopSizeRect.class, okOut.get(0));
      assertInstanceOf(ExtendedDesktopSizeEvent.class, okOut.get(1));
    } finally {
      okPayload.release();
    }
  }

  @Test
  void xvpDecoderAndEncoderRoundTripWireFormat() {
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new FrameDecoderHandler(PixelFormat.RGB_888), InputEventEncoder.INSTANCE);
    try {
      ByteBuf srv = Unpooled.buffer(4);
      srv.writeByte(ServerEvent.CD_XVP.getType())
          .writeByte(0)
          .writeByte(1)
          .writeByte(XvpEvent.CODE_INIT);
      channel.writeInbound(srv);
      XvpEvent evt = assertInstanceOf(XvpEvent.class, channel.readInbound());
      assertEquals(1, evt.version());
      assertTrue(evt.isInit());

      channel.writeOutbound(XvpClientEvent.reboot());
      ByteBuf out = channel.readOutbound();
      try {
        assertEquals(4, out.readableBytes());
        assertEquals(ClientEventType.CD_XVP, out.readUnsignedByte());
        assertEquals(0, out.readUnsignedByte());
        assertEquals(1, out.readUnsignedByte());
        assertEquals(XvpClientEvent.CODE_REBOOT, out.readUnsignedByte());
      } finally {
        out.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void extendedClipboardIncomingRequestAndPeekEmitEvents() {
    EmbeddedChannel channel = new EmbeddedChannel(new FrameDecoderHandler(PixelFormat.RGB_888));
    try {
      ByteBuf req = Unpooled.buffer(12);
      req.writeByte(ServerEvent.SERVER_CUT_TEXT.getType()).writeZero(3).writeInt(-4);
      req.writeInt(ExtendedClipboard.ACTION_REQUEST | ExtendedClipboard.FORMAT_TEXT);
      channel.writeInbound(req);
      ExtendedClipboardRequestEvent reqEvt =
          assertInstanceOf(ExtendedClipboardRequestEvent.class, channel.readInbound());
      assertFalse(reqEvt.isPeek());
      assertEquals(ExtendedClipboard.FORMAT_TEXT, reqEvt.formats());

      ByteBuf peek = Unpooled.buffer(12);
      peek.writeByte(ServerEvent.SERVER_CUT_TEXT.getType()).writeZero(3).writeInt(-4);
      peek.writeInt(ExtendedClipboard.ACTION_PEEK | ExtendedClipboard.FORMAT_TEXT);
      channel.writeInbound(peek);
      ExtendedClipboardRequestEvent peekEvt =
          assertInstanceOf(ExtendedClipboardRequestEvent.class, channel.readInbound());
      assertTrue(peekEvt.isPeek());
      assertEquals(ExtendedClipboard.FORMAT_TEXT, peekEvt.formats());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void turboVncFineGrainedQualityAndSubsamplingHelpersClampProperly() {
    assertEquals(-512, Encoding.fineGrainedJpegQuality(-5));
    assertEquals(-412, Encoding.fineGrainedJpegQuality(150));
    assertEquals(-427, Encoding.fineGrainedJpegQuality(85));
    assertEquals(Encoding.SUBSAMPLING_444, Encoding.subsamplingLevel(-999));
    assertEquals(Encoding.SUBSAMPLING_440, Encoding.subsamplingLevel(-700));
  }

  private static ByteBuf buildServerInit(int width, int height, String name) {
    byte[] nameBytes = name.getBytes(StandardCharsets.US_ASCII);
    ByteBuf buf = Unpooled.buffer(24 + nameBytes.length);
    buf.writeShort(width).writeShort(height);
    buf.writeByte(32).writeByte(24).writeByte(0).writeByte(1);
    buf.writeShort(255).writeShort(255).writeShort(255);
    buf.writeByte(16).writeByte(8).writeByte(0);
    buf.writeZero(3);
    buf.writeInt(nameBytes.length).writeBytes(nameBytes);
    return buf;
  }
}
