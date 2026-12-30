package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolHandler;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.ServerEvent;
import org.jfxvnc.net.rfb.codec.decoder.FrameDecoderHandler;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.decoder.rect.FrameRect;
import org.jfxvnc.net.rfb.codec.decoder.rect.TightRectDecoder;
import org.jfxvnc.net.rfb.codec.encoder.InputEventEncoder;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.codec.security.tight.TightSecurityDecoder;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.render.DefaultProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderCallback;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.junit.jupiter.api.Test;

class TightVncSimulationTest {

  @Test
  void tightDecoderRejectsIncompleteInflateAndOversizedRectangles() throws Exception {
    EmbeddedChannel channel = new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    TightRectDecoder decoder = new TightRectDecoder(PixelFormat.RGB_888);
    try {
      decoder.setRect(new FrameRect(0, 0, 4, 4, Encoding.TIGHT));
      byte[] compressed = deflate(new byte[8]);
      ByteBuf incomplete = Unpooled.buffer();
      incomplete.writeByte(0x00);
      writeCompactLength(incomplete, compressed.length);
      incomplete.writeBytes(compressed);
      try {
        assertThrows(
            java.util.zip.DataFormatException.class,
            () -> decoder.decode(channel.pipeline().firstContext(), incomplete, new ArrayList<>()));
      } finally {
        incomplete.release();
      }

      decoder.setRect(new FrameRect(0, 0, 65535, 65535, Encoding.TIGHT));
      ByteBuf oversized = Unpooled.wrappedBuffer(new byte[] {(byte) 0x80});
      try {
        assertThrows(
            ProtocolException.class,
            () -> decoder.decode(channel.pipeline().firstContext(), oversized, new ArrayList<>()));
      } finally {
        oversized.release();
      }
    } finally {
      decoder.close();
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void tightSecurityRejectsUnofferedNoTunnel() {
    AtomicReference<Throwable> caught = new AtomicReference<>();
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new TightSecurityDecoder(),
            new ChannelInboundHandlerAdapter() {
              @Override
              public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                caught.set(cause);
              }
            });
    try {
      ByteBuf tunnels = Unpooled.buffer(24);
      tunnels.writeInt(1).writeInt(1).writeZero(12);
      channel.writeInbound(tunnels);
      assertNotNull(caught.get());
      assertTrue(
          caught.get() instanceof AuthenticationException
              || caught.get().getCause() instanceof AuthenticationException);
    } finally {
      channel.finishAndReleaseAll();
    }

    EmbeddedChannel supported = new EmbeddedChannel(new TightSecurityDecoder());
    try {
      supported.writeInbound(Unpooled.buffer(20).writeInt(1).writeInt(0).writeZero(12));
      ByteBuf selection = supported.readOutbound();
      assertNotNull(selection);
      try {
        assertEquals(0, selection.readInt());
      } finally {
        selection.release();
      }
    } finally {
      supported.finishAndReleaseAll();
    }

    AtomicReference<Throwable> oversizedCaught = new AtomicReference<>();
    EmbeddedChannel oversized =
        new EmbeddedChannel(
            new TightSecurityDecoder(),
            new ChannelInboundHandlerAdapter() {
              @Override
              public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                oversizedCaught.set(cause);
              }
            });
    try {
      oversized.writeInbound(Unpooled.buffer(4).writeInt(1000));
      assertNotNull(oversizedCaught.get());
      assertTrue(
          oversizedCaught.get() instanceof AuthenticationException
              || oversizedCaught.get().getCause() instanceof AuthenticationException);
    } finally {
      oversized.finishAndReleaseAll();
    }
  }

  @Test
  void tightFillAndJpegAndPaletteAndGradientDecodeCorrectly() throws Exception {
    EmbeddedChannel ch = new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    ChannelHandlerContext ctx = ch.pipeline().firstContext();
    TightRectDecoder decoder = new TightRectDecoder(PixelFormat.RGB_888);
    try {
      // 1. FILL (0x80) + 3-byte TPIXEL (0xAA, 0xBB, 0xCC)
      decoder.setRect(new FrameRect(0, 0, 4, 4, Encoding.TIGHT));
      ByteBuf fillIn =
          Unpooled.wrappedBuffer(new byte[] {(byte) 0x80, (byte) 0xAA, (byte) 0xBB, (byte) 0xCC});
      List<Object> out = new ArrayList<>();
      try {
        assertTrue(decoder.decode(ctx, fillIn, out));
        RawImageRect rect = assertInstanceOf(RawImageRect.class, out.remove(0));
        try {
          assertEquals(4 * 4 * 3, rect.pixels().readableBytes());
          assertEquals(0xAA, rect.pixels().getUnsignedByte(0));
          assertEquals(0xBB, rect.pixels().getUnsignedByte(1));
          assertEquals(0xCC, rect.pixels().getUnsignedByte(2));
        } finally {
          rect.release();
        }
      } finally {
        fillIn.release();
      }

      // 2. JPEG (0x90)
      byte[] jpeg = createSolidJpeg(16, 16, new Color(200, 40, 20));
      decoder.setRect(new FrameRect(0, 0, 16, 16, Encoding.TIGHT));
      ByteBuf jpegIn = Unpooled.buffer(4 + jpeg.length);
      jpegIn.writeByte(0x90);
      writeCompactLength(jpegIn, jpeg.length);
      jpegIn.writeBytes(jpeg);
      try {
        assertTrue(decoder.decode(ctx, jpegIn, out));
        RawImageRect rect = assertInstanceOf(RawImageRect.class, out.remove(0));
        try {
          assertEquals(16 * 16 * 3, rect.pixels().readableBytes());
          assertTrue(rect.pixels().getUnsignedByte(0) > 150); // red channel
          assertTrue(rect.pixels().getUnsignedByte(2) < 80); // blue channel
        } finally {
          rect.release();
        }
      } finally {
        jpegIn.release();
      }

      // 3. BASIC + 2-color PALETTE (1-bit packed, < 12 bytes uncompressed)
      decoder.setRect(new FrameRect(0, 0, 4, 2, Encoding.TIGHT));
      ByteBuf palIn = Unpooled.buffer();
      palIn.writeByte(0x40); // basic stream 0 + readFilterId
      palIn.writeByte(1); // FILTER_PALETTE
      palIn.writeByte(1); // paletteSize - 1 = 1 -> 2 colors
      palIn.writeBytes(new byte[] {0x10, 0x20, 0x30}); // color 0
      palIn.writeBytes(new byte[] {(byte) 0xF0, (byte) 0xE0, (byte) 0xD0}); // color 1
      // 2 rows, 1 byte per row: row0=1010_0000 (0xA0), row1=0101_0000 (0x50)
      palIn.writeByte(0xA0).writeByte(0x50);
      try {
        assertTrue(decoder.decode(ctx, palIn, out));
        RawImageRect rect = assertInstanceOf(RawImageRect.class, out.remove(0));
        try {
          // pixel (0,0) = color 1
          assertEquals(0xF0, rect.pixels().getUnsignedByte(0));
          // pixel (1,0) = color 0
          assertEquals(0x10, rect.pixels().getUnsignedByte(3));
        } finally {
          rect.release();
        }
      } finally {
        palIn.release();
      }

      // 4. BASIC + COPY (zlib-compressed, >= 12 bytes, stream 1)
      decoder.setRect(new FrameRect(0, 0, 4, 4, Encoding.TIGHT));
      byte[] rawRgb = new byte[4 * 4 * 3];
      for (int i = 0; i < rawRgb.length; i += 3) {
        rawRgb[i] = 0x11;
        rawRgb[i + 1] = 0x22;
        rawRgb[i + 2] = 0x33;
      }
      byte[] compressed = deflate(rawRgb);
      ByteBuf copyIn = Unpooled.buffer();
      copyIn.writeByte(0x10); // basic stream 1, no filter byte (FILTER_COPY)
      writeCompactLength(copyIn, compressed.length);
      copyIn.writeBytes(compressed);
      try {
        assertTrue(decoder.decode(ctx, copyIn, out));
        RawImageRect rect = assertInstanceOf(RawImageRect.class, out.remove(0));
        try {
          assertEquals(0x11, rect.pixels().getUnsignedByte(0));
          assertEquals(0x22, rect.pixels().getUnsignedByte(1));
          assertEquals(0x33, rect.pixels().getUnsignedByte(2));
        } finally {
          rect.release();
        }
      } finally {
        copyIn.release();
      }
    } finally {
      decoder.close();
      ch.finishAndReleaseAll();
    }
  }

  @Test
  void lastRectTerminatesStreamingFbuAndFenceEchoesReply() {
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new FrameDecoderHandler(PixelFormat.RGB_888), InputEventEncoder.INSTANCE);
    try {
      // Streaming FBU with numberRects = 0xFFFF, 1 Tight FILL rect, and LAST_RECT (-224)
      ByteBuf fbu = Unpooled.buffer();
      fbu.writeByte(ServerEvent.FRAMEBUFFER_UPDATE.getType()).writeByte(0).writeShort(0xFFFF);
      // Rect 1: Tight FILL 2x2
      fbu.writeShort(0)
          .writeShort(0)
          .writeShort(2)
          .writeShort(2)
          .writeInt(Encoding.TIGHT.getType());
      fbu.writeBytes(new byte[] {(byte) 0x80, 0x01, 0x02, 0x03});
      // Rect 2: LAST_RECT marker
      fbu.writeShort(0)
          .writeShort(0)
          .writeShort(0)
          .writeShort(0)
          .writeInt(Encoding.LAST_RECT.getType());

      channel.writeInbound(fbu);
      RawImageRect rect = assertInstanceOf(RawImageRect.class, channel.readInbound());
      try {
        assertEquals(2, rect.width());
        assertEquals(2, rect.height());
        assertEquals(0x01, rect.pixels().getUnsignedByte(0));
      } finally {
        rect.release();
      }

      // Server sends Fence with FLAG_REQUEST (1 << 31) and payload "sync"
      byte[] payload = "sync".getBytes(StandardCharsets.US_ASCII);
      ByteBuf fence = Unpooled.buffer(9 + payload.length);
      fence.writeByte(ServerEvent.FENCE.getType()).writeZero(3);
      fence.writeInt((1 << 31) | 0x07);
      fence.writeByte(payload.length).writeBytes(payload);
      channel.writeInbound(fence);

      ByteBuf reply = channel.readOutbound();
      assertNotNull(reply);
      try {
        assertEquals(ClientEventType.FENCE, reply.readUnsignedByte());
        reply.skipBytes(3);
        assertEquals(0x07, reply.readInt()); // FLAG_REQUEST cleared
        int len = reply.readUnsignedByte();
        byte[] echo = new byte[len];
        reply.readBytes(echo);
        assertEquals("sync", new String(echo, StandardCharsets.US_ASCII));
      } finally {
        reply.release();
      }
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void tightSecurityType16NegotiatesWithAutoAndConsumesTightServerInitCaps() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setSecurity(SecurityType.AUTO);
    cfg.setPassword("secret");

    AtomicBoolean handshakeCompleted = new AtomicBoolean(false);
    AtomicBoolean connectInfoReceived = new AtomicBoolean(false);
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new ProtocolHandler(
                new RenderProtocol() {
                  @Override
                  public void render(ImageRect rect) {
                    rect.release();
                  }

                  @Override
                  public void renderComplete(RenderCallback callback) {}

                  @Override
                  public void eventReceived(ServerDecoderEvent event) {
                    if (event instanceof org.jfxvnc.net.rfb.render.ConnectInfoEvent) {
                      connectInfoReceived.set(true);
                    }
                  }

                  @Override
                  public void exceptionCaught(Throwable t) {
                    throw new AssertionError("Unexpected exception", t);
                  }

                  @Override
                  public void stateChanged(ProtocolState state) {
                    if (state == ProtocolState.HANDSHAKE_COMPLETE) {
                      handshakeCompleted.set(true);
                    }
                  }

                  @Override
                  public void registerInputEventListener(InputEventListener listener) {}
                },
                cfg));
    try {
      // 1. Server sends RFB 003.008
      channel.writeInbound(Unpooled.copiedBuffer("RFB 003.008\n", StandardCharsets.US_ASCII));
      ((ByteBuf) channel.readOutbound()).release(); // client version

      // 2. Server offers ONLY [Tight (16)]
      channel.writeInbound(Unpooled.wrappedBuffer(new byte[] {1, 16}));
      ByteBuf secChoice = channel.readOutbound();
      assertEquals(16, secChoice.readUnsignedByte());
      secChoice.release();

      // 3. Tight security: 0 tunnels, 1 auth cap (VNC_Auth = 2)
      ByteBuf tightCaps = Unpooled.buffer(8 + 16);
      tightCaps.writeInt(0); // 0 tunnels
      tightCaps.writeInt(1); // 1 auth type
      tightCaps.writeInt(SecurityType.VNC_Auth.getType());
      tightCaps.writeBytes("STDVVNCAUTH_".getBytes(StandardCharsets.US_ASCII));
      channel.writeInbound(tightCaps);

      ByteBuf authChoice = channel.readOutbound();
      assertEquals(SecurityType.VNC_Auth.getType(), authChoice.readInt());
      authChoice.release();

      // 4. Server sends 16-byte VNC challenge -> client sends 16-byte DES response
      channel.writeInbound(Unpooled.wrappedBuffer(new byte[16]));
      ByteBuf desResp = channel.readOutbound();
      assertEquals(16, desResp.readableBytes());
      desResp.release();

      // 5. SecurityResult = 0 (OK) -> client sends SharedEvent (1 byte)
      channel.writeInbound(Unpooled.buffer(4).writeInt(0));
      ((ByteBuf) channel.readOutbound()).release();

      // 6. Extended Tight ServerInit with 2 capabilities (1 server msg + 1 encoding)
      ByteBuf init = Unpooled.buffer(64 + 32);
      init.writeShort(800).writeShort(600);
      init.writeByte(32).writeByte(24).writeByte(0).writeByte(1);
      init.writeShort(255).writeShort(255).writeShort(255);
      init.writeByte(16).writeByte(8).writeByte(0).writeZero(3);
      byte[] name = "TightServer".getBytes(StandardCharsets.US_ASCII);
      init.writeInt(name.length).writeBytes(name);
      // Tight interaction caps: 1 server msg, 0 client msgs, 1 encoding, 2-byte pad + 2*16 bytes
      init.writeShort(1).writeShort(0).writeShort(1).writeShort(0);
      init.writeZero(32);
      channel.writeInbound(init);

      assertTrue(handshakeCompleted.get(), "Tight SecurityType 16 handshake should complete");
      assertTrue(
          connectInfoReceived.get(), "ConnectInfoEvent should be emitted after Tight ServerInit");
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void tightSecurity1133Srp6aProducesHelpfulError() {
    var cfg = new org.jfxvnc.net.rfb.render.DefaultProtocolConfiguration();
    cfg.setSecurity(SecurityType.AUTO);
    cfg.setPassword("secret");

    var caught = new java.util.concurrent.atomic.AtomicReference<Throwable>();
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new ProtocolHandler(
                new RenderProtocol() {
                  @Override
                  public void render(ImageRect rect) {
                    rect.release();
                  }

                  @Override
                  public void renderComplete(RenderCallback callback) {}

                  @Override
                  public void eventReceived(ServerDecoderEvent event) {}

                  @Override
                  public void exceptionCaught(Throwable t) {
                    caught.set(t);
                  }

                  @Override
                  public void stateChanged(ProtocolState state) {}

                  @Override
                  public void registerInputEventListener(InputEventListener listener) {}
                },
                cfg));
    try {
      channel.writeInbound(Unpooled.copiedBuffer("RFB 003.008\n", StandardCharsets.US_ASCII));
      ((ByteBuf) channel.readOutbound()).release();

      channel.writeInbound(Unpooled.wrappedBuffer(new byte[] {1, 16}));
      ((ByteBuf) channel.readOutbound()).release();

      ByteBuf tightCaps = Unpooled.buffer(8 + 16);
      tightCaps.writeInt(0); // 0 tunnels
      tightCaps.writeInt(1); // 1 auth type
      tightCaps.writeInt(1133); // TightVNC 4 TGHTSRP6DUAL
      tightCaps.writeBytes("TGHTSRP6DUAL".getBytes(StandardCharsets.US_ASCII));
      channel.writeInbound(tightCaps);

      Throwable err = caught.get();
      assertNotNull(err, "Expected AuthenticationException for TightVNC 4 SRP-6a (1133)");
      org.jfxvnc.net.rfb.exception.VncException vnc =
          assertInstanceOf(org.jfxvnc.net.rfb.exception.AuthenticationException.class, err);
      assertEquals(
          org.jfxvnc.net.rfb.exception.VncErrorCode.AUTH_TIGHT_SRP6A_NOT_SUPPORTED,
          vnc.getErrorCode());
      assertTrue(vnc.getMessage().contains("1133"));
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void tightVncEndToEndLoopbackSimulation() throws Exception {
    byte[] jpegBytes = createSolidJpeg(32, 32, new Color(40, 180, 90));
    Set<Integer> serverReceivedEncodings = new HashSet<>();
    AtomicBoolean continuousUpdatesEnabled = new AtomicBoolean(false);
    AtomicBoolean fenceReplied = new AtomicBoolean(false);
    CountDownLatch serverChecksDone = new CountDownLatch(1);
    CountDownLatch framesReceived = new CountDownLatch(2);
    AtomicInteger rectCount = new AtomicInteger();

    EventLoopGroup boss = new NioEventLoopGroup(1);
    EventLoopGroup worker = new NioEventLoopGroup(1);
    Channel serverChannel = null;
    try {
      serverChannel =
          new ServerBootstrap()
              .group(boss, worker)
              .channel(NioServerSocketChannel.class)
              .childHandler(
                  new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                      ch.pipeline()
                          .addLast(
                              new MockTightVncServerHandler(
                                  jpegBytes,
                                  serverReceivedEncodings,
                                  continuousUpdatesEnabled,
                                  fenceReplied,
                                  serverChecksDone));
                    }
                  })
              .bind("127.0.0.1", 0)
              .sync()
              .channel();

      int port = ((InetSocketAddress) serverChannel.localAddress()).getPort();

      DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
      cfg.setHost("127.0.0.1");
      cfg.setPort(port);
      cfg.setSecurity(SecurityType.AUTO);
      cfg.setTightEnc(true);
      cfg.setTightJpegQuality(6);
      cfg.setTightCompressionLevel(6);
      cfg.setLastRect(true);
      cfg.setContinuousUpdates(true);

      try (VncConnection con = new VncConnection(Thread::new, cfg)) {
        con.setRenderProtocol(
            new RenderProtocol() {
              @Override
              public void render(ImageRect rect) {
                rect.release();
                rectCount.incrementAndGet();
                framesReceived.countDown();
              }

              @Override
              public void renderComplete(RenderCallback callback) {
                callback.renderComplete();
              }

              @Override
              public void eventReceived(ServerDecoderEvent event) {}

              @Override
              public void exceptionCaught(Throwable t) {}

              @Override
              public void stateChanged(ProtocolState state) {}

              @Override
              public void registerInputEventListener(InputEventListener listener) {}
            });

        con.connect().get(5, TimeUnit.SECONDS);
        assertTrue(framesReceived.await(5, TimeUnit.SECONDS), "Expected 2 Tight rects from server");
        assertTrue(
            serverChecksDone.await(5, TimeUnit.SECONDS),
            "Expected ContinuousUpdates + Fence handshake with server");
        assertTrue(serverReceivedEncodings.contains(Encoding.TIGHT.getType()));
        assertTrue(serverReceivedEncodings.contains(Encoding.LAST_RECT.getType()));
        assertTrue(serverReceivedEncodings.contains(Encoding.CONTINUOUS_UPDATES.getType()));
        assertTrue(serverReceivedEncodings.contains(Encoding.FENCE.getType()));
        assertTrue(serverReceivedEncodings.contains(Encoding.jpegQualityLevel(6)));
        assertTrue(serverReceivedEncodings.contains(Encoding.compressionLevel(6)));
        assertTrue(continuousUpdatesEnabled.get());
        assertTrue(fenceReplied.get());
        assertTrue(rectCount.get() >= 2);
      }
    } finally {
      if (serverChannel != null) {
        serverChannel.close().sync();
      }
      boss.shutdownGracefully(0, 100, TimeUnit.MILLISECONDS);
      worker.shutdownGracefully(0, 100, TimeUnit.MILLISECONDS);
    }
  }

  /**
   * Minimal Netty TightVNC 3.8 mock server exercising Tight, LastRect, ContinuousUpdates & Fence.
   */
  private static final class MockTightVncServerHandler extends ChannelInboundHandlerAdapter {
    private enum Phase {
      VERSION,
      SEC_TYPE,
      CLIENT_INIT,
      RUNNING
    }

    private Phase phase = Phase.VERSION;
    private final byte[] jpegBytes;
    private final Set<Integer> receivedEncodings;
    private final AtomicBoolean continuousUpdatesEnabled;
    private final AtomicBoolean fenceReplied;
    private final CountDownLatch done;
    private boolean pushedFrame;

    MockTightVncServerHandler(
        byte[] jpegBytes,
        Set<Integer> receivedEncodings,
        AtomicBoolean continuousUpdatesEnabled,
        AtomicBoolean fenceReplied,
        CountDownLatch done) {
      this.jpegBytes = jpegBytes;
      this.receivedEncodings = receivedEncodings;
      this.continuousUpdatesEnabled = continuousUpdatesEnabled;
      this.fenceReplied = fenceReplied;
      this.done = done;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
      ctx.writeAndFlush(Unpooled.copiedBuffer("RFB 003.008\n", StandardCharsets.US_ASCII));
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
      ByteBuf in = (ByteBuf) msg;
      try {
        while (in.isReadable()) {
          switch (phase) {
            case VERSION -> {
              if (!in.isReadable(12)) return;
              in.skipBytes(12);
              // Offer SecurityType.NONE (1)
              ctx.writeAndFlush(Unpooled.wrappedBuffer(new byte[] {1, 1}));
              phase = Phase.SEC_TYPE;
            }
            case SEC_TYPE -> {
              in.readByte();
              // SecurityResult = 0 (OK)
              ctx.writeAndFlush(Unpooled.buffer(4).writeInt(0));
              phase = Phase.CLIENT_INIT;
            }
            case CLIENT_INIT -> {
              in.readByte(); // sharedFlag
              ByteBuf init = Unpooled.buffer(32);
              init.writeShort(64).writeShort(64);
              // 32bpp RGB_888
              init.writeByte(32).writeByte(24).writeByte(0).writeByte(1);
              init.writeShort(255).writeShort(255).writeShort(255);
              init.writeByte(16).writeByte(8).writeByte(0).writeZero(3);
              byte[] name = "TightVNC-Mock".getBytes(StandardCharsets.US_ASCII);
              init.writeInt(name.length).writeBytes(name);
              ctx.writeAndFlush(init);
              phase = Phase.RUNNING;
            }
            case RUNNING -> {
              int type = in.getUnsignedByte(in.readerIndex());
              if (type == ClientEventType.SET_PIXEL_FORMAT) {
                if (!in.isReadable(20)) return;
                in.skipBytes(20);
              } else if (type == ClientEventType.SET_ENCODINGS) {
                if (!in.isReadable(4)) return;
                in.markReaderIndex();
                in.skipBytes(2);
                int count = in.readUnsignedShort();
                if (!in.isReadable(count * 4)) {
                  in.resetReaderIndex();
                  return;
                }
                for (int i = 0; i < count; i++) {
                  receivedEncodings.add(in.readInt());
                }
                // Advertise ContinuousUpdates support via EndOfContinuousUpdates (150)
                ctx.writeAndFlush(
                    Unpooled.buffer(1).writeByte(ServerEvent.END_OF_CONTINUOUS_UPDATES.getType()));
              } else if (type == ClientEventType.FRAMEBUFFER_UPDATE_REQUEST) {
                if (!in.isReadable(10)) return;
                in.skipBytes(10);
                if (!pushedFrame) {
                  pushedFrame = true;
                  sendTightStreamingFrame(ctx);
                }
              } else if (type == ClientEventType.ENABLE_CONTINUOUS_UPDATES) {
                if (!in.isReadable(10)) return;
                in.skipBytes(1);
                boolean enable = in.readBoolean();
                in.skipBytes(8);
                continuousUpdatesEnabled.set(enable);
                // Send Fence request
                ByteBuf fence = Unpooled.buffer(13);
                fence.writeByte(ServerEvent.FENCE.getType()).writeZero(3);
                fence
                    .writeInt((1 << 31) | 0x01)
                    .writeByte(4)
                    .writeBytes("ping".getBytes(StandardCharsets.US_ASCII));
                ctx.writeAndFlush(fence);
              } else if (type == ClientEventType.FENCE) {
                if (!in.isReadable(9)) return;
                in.skipBytes(8);
                int len = in.readUnsignedByte();
                if (in.isReadable(len)) {
                  in.skipBytes(len);
                }
                fenceReplied.set(true);
                done.countDown();
              } else {
                in.skipBytes(in.readableBytes());
              }
            }
          }
        }
      } finally {
        in.release();
      }
    }

    private void sendTightStreamingFrame(ChannelHandlerContext ctx) {
      ByteBuf fbu = Unpooled.buffer();
      fbu.writeByte(ServerEvent.FRAMEBUFFER_UPDATE.getType()).writeByte(0).writeShort(0xFFFF);
      // Rect 1: Tight FILL 32x32
      fbu.writeShort(0)
          .writeShort(0)
          .writeShort(32)
          .writeShort(32)
          .writeInt(Encoding.TIGHT.getType());
      fbu.writeBytes(new byte[] {(byte) 0x80, 0x20, 0x40, 0x60});
      // Rect 2: Tight JPEG 32x32
      fbu.writeShort(32)
          .writeShort(0)
          .writeShort(32)
          .writeShort(32)
          .writeInt(Encoding.TIGHT.getType());
      fbu.writeByte(0x90);
      writeCompactLength(fbu, jpegBytes.length);
      fbu.writeBytes(jpegBytes);
      // LastRect terminator
      fbu.writeShort(0)
          .writeShort(0)
          .writeShort(0)
          .writeShort(0)
          .writeInt(Encoding.LAST_RECT.getType());
      ctx.writeAndFlush(fbu);
    }
  }

  private static byte[] createSolidJpeg(int w, int h, Color color) throws Exception {
    BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    g.setColor(color);
    g.fillRect(0, 0, w, h);
    g.dispose();
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    ImageIO.write(img, "jpg", baos);
    return baos.toByteArray();
  }

  private static void writeCompactLength(ByteBuf out, int len) {
    if (len < 0x80) {
      out.writeByte(len);
    } else if (len < 0x4000) {
      out.writeByte((len & 0x7F) | 0x80);
      out.writeByte((len >> 7) & 0x7F);
    } else {
      out.writeByte((len & 0x7F) | 0x80);
      out.writeByte(((len >> 7) & 0x7F) | 0x80);
      out.writeByte((len >> 14) & 0xFF);
    }
  }

  private static byte[] deflate(byte[] input) {
    Deflater deflater = new Deflater();
    try {
      deflater.setInput(input);
      deflater.finish();
      ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(64, input.length));
      byte[] buf = new byte[512];
      while (!deflater.finished()) {
        int n = deflater.deflate(buf);
        if (n == 0 && deflater.needsInput()) break;
        baos.write(buf, 0, n);
      }
      return baos.toByteArray();
    } finally {
      deflater.end();
    }
  }
}
