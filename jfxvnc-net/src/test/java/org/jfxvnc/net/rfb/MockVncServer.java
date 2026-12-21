package org.jfxvnc.net.rfb;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.ServerEvent;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lightweight Netty-based RFB 3.8 mock VNC server for automated loopback tests and interactive
 * viewer simulation ({@code mise run sim}).
 */
public final class MockVncServer implements AutoCloseable {

  private static final Logger logger = LoggerFactory.getLogger(MockVncServer.class);

  private final int width;
  private final int height;
  private final String serverName;
  private final EventLoopGroup bossGroup = new NioEventLoopGroup(1);
  private final EventLoopGroup workerGroup = new NioEventLoopGroup(1);
  private Channel serverChannel;

  public MockVncServer(int width, int height, String serverName) {
    this.width = width;
    this.height = height;
    this.serverName = serverName;
  }

  public int start(int port) throws InterruptedException {
    ServerBootstrap b =
        new ServerBootstrap()
            .group(bossGroup, workerGroup)
            .channel(NioServerSocketChannel.class)
            .childHandler(
                new ChannelInitializer<SocketChannel>() {
                  @Override
                  protected void initChannel(SocketChannel ch) {
                    ch.pipeline().addLast(new MockRfbHandler(width, height, serverName));
                  }
                });
    serverChannel = b.bind("127.0.0.1", port).sync().channel();
    int boundPort = ((InetSocketAddress) serverChannel.localAddress()).getPort();
    logger.info("MockVncServer listening on 127.0.0.1:{} ({}x{})", boundPort, width, height);
    return boundPort;
  }

  @Override
  public void close() {
    if (serverChannel != null) {
      serverChannel.close().syncUninterruptibly();
    }
    workerGroup.shutdownGracefully(50, 500, TimeUnit.MILLISECONDS).syncUninterruptibly();
    bossGroup.shutdownGracefully(50, 500, TimeUnit.MILLISECONDS).syncUninterruptibly();
  }

  private static final class MockRfbHandler extends ChannelInboundHandlerAdapter {
    private enum Phase {
      VERSION,
      SECURITY_TYPE,
      CLIENT_INIT,
      NORMAL
    }

    private final int width;
    private final int height;
    private final String serverName;
    private Phase phase = Phase.VERSION;
    private int frameCounter;
    private ByteBuf acc;

    MockRfbHandler(int width, int height, String serverName) {
      this.width = width;
      this.height = height;
      this.serverName = serverName;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
      acc = ctx.alloc().buffer(256);
      ByteBuf ver = ctx.alloc().buffer(12);
      ver.writeBytes(ProtocolVersion.RFB_3_8.getBytes());
      ctx.writeAndFlush(ver);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
      if (acc != null) {
        acc.release();
        acc = null;
      }
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
      ByteBuf in = (ByteBuf) msg;
      try {
        acc.writeBytes(in);
      } finally {
        in.release();
      }

      boolean progress = true;
      while (progress && acc.isReadable()) {
        progress =
            switch (phase) {
              case VERSION -> handleVersion(ctx);
              case SECURITY_TYPE -> handleSecurityType(ctx);
              case CLIENT_INIT -> handleClientInit(ctx);
              case NORMAL -> handleClientMessage(ctx);
            };
      }
      acc.discardReadBytes();
    }

    private boolean handleVersion(ChannelHandlerContext ctx) {
      if (acc.readableBytes() < 12) {
        return false;
      }
      acc.skipBytes(12);
      // Offer SecurityType.NONE (1)
      ByteBuf secTypes = ctx.alloc().buffer(2);
      secTypes.writeByte(1);
      secTypes.writeByte(SecurityType.NONE.getType());
      ctx.writeAndFlush(secTypes);
      phase = Phase.SECURITY_TYPE;
      return true;
    }

    private boolean handleSecurityType(ChannelHandlerContext ctx) {
      if (acc.readableBytes() < 1) {
        return false;
      }
      acc.readUnsignedByte();
      // RFB 3.8 SecurityResult: 0 = OK
      ByteBuf result = ctx.alloc().buffer(4);
      result.writeInt(0);
      ctx.writeAndFlush(result);
      phase = Phase.CLIENT_INIT;
      return true;
    }

    private boolean handleClientInit(ChannelHandlerContext ctx) {
      if (acc.readableBytes() < 1) {
        return false;
      }
      acc.readUnsignedByte(); // shared flag
      byte[] nameBytes = serverName.getBytes(StandardCharsets.UTF_8);
      ByteBuf init = ctx.alloc().buffer(24 + nameBytes.length);
      init.writeShort(width);
      init.writeShort(height);
      // PixelFormat: 32bpp, depth 24, little-endian, true-color, RGB888
      init.writeByte(32);
      init.writeByte(24);
      init.writeByte(0);
      init.writeByte(1);
      init.writeShort(255);
      init.writeShort(255);
      init.writeShort(255);
      init.writeByte(16);
      init.writeByte(8);
      init.writeByte(0);
      init.writeZero(3);
      init.writeInt(nameBytes.length);
      init.writeBytes(nameBytes);
      ctx.writeAndFlush(init);
      phase = Phase.NORMAL;
      return true;
    }

    private boolean handleClientMessage(ChannelHandlerContext ctx) {
      int msgType = acc.getUnsignedByte(acc.readerIndex());
      return switch (msgType) {
        case ClientEventType.SET_PIXEL_FORMAT -> {
          if (acc.readableBytes() < 20) {
            yield false;
          }
          acc.skipBytes(20);
          yield true;
        }
        case ClientEventType.SET_ENCODINGS -> {
          if (acc.readableBytes() < 4) {
            yield false;
          }
          int count = acc.getUnsignedShort(acc.readerIndex() + 2);
          int total = 4 + count * 4;
          if (acc.readableBytes() < total) {
            yield false;
          }
          acc.skipBytes(total);
          yield true;
        }
        case ClientEventType.FRAMEBUFFER_UPDATE_REQUEST -> {
          if (acc.readableBytes() < 10) {
            yield false;
          }
          acc.skipBytes(10);
          sendAnimatedFrame(ctx);
          yield true;
        }
        case ClientEventType.KEY_EVENT -> {
          if (acc.readableBytes() < 8) {
            yield false;
          }
          acc.skipBytes(8);
          yield true;
        }
        case ClientEventType.POINTER_EVENT -> {
          if (acc.readableBytes() < 6) {
            yield false;
          }
          acc.skipBytes(6);
          yield true;
        }
        case ClientEventType.CLIENT_CUT_TEXT -> {
          if (acc.readableBytes() < 8) {
            yield false;
          }
          int len = acc.getInt(acc.readerIndex() + 4);
          if (acc.readableBytes() < 8 + len) {
            yield false;
          }
          acc.skipBytes(8 + len);
          yield true;
        }
        default -> {
          acc.skipBytes(acc.readableBytes());
          yield false;
        }
      };
    }

    private void sendAnimatedFrame(ChannelHandlerContext ctx) {
      int step = frameCounter++;
      int boxW = Math.min(64, width);
      int boxH = Math.min(64, height);
      int boxX = (step * 8) % Math.max(1, width - boxW + 1);
      int boxY = (step * 4) % Math.max(1, height - boxH + 1);

      // Emit a single RRE rectangle covering the whole framebuffer (very compact & fast)
      ByteBuf fbu = ctx.alloc().buffer(4 + 12 + 4 + 4 + (4 + 8));
      fbu.writeByte(ServerEvent.FRAMEBUFFER_UPDATE.getType());
      fbu.writeByte(0); // padding
      fbu.writeShort(1); // 1 rect

      fbu.writeShort(0);
      fbu.writeShort(0);
      fbu.writeShort(width);
      fbu.writeShort(height);
      fbu.writeInt(Encoding.RRE.getType());

      fbu.writeInt(1); // 1 moving subrect
      // Background BGRX: dark slate #182028
      fbu.writeByte(0x28).writeByte(0x20).writeByte(0x18).writeByte(0x00);
      // Moving box BGRX: cyan/amber cycling
      fbu.writeByte((step * 7) & 0xFF).writeByte(0xC0).writeByte(0x30).writeByte(0x00);
      fbu.writeShort(boxX).writeShort(boxY).writeShort(boxW).writeShort(boxH);
      ctx.writeAndFlush(fbu);
    }
  }

  public static void main(String[] args) throws Exception {
    int port = Integer.parseInt(System.getenv().getOrDefault("VNC_PORT", "5900"));
    try (MockVncServer server = new MockVncServer(800, 600, "JFXVNC Simulation Server")) {
      int bound = server.start(port);
      System.out.printf(
          "Mock VNC server running on 127.0.0.1:%d (Security: NONE). Press Ctrl+C to stop.%n",
          bound);
      server.serverChannel.closeFuture().sync();
    }
  }
}
