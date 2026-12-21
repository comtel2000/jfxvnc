package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.EncoderException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.jfxvnc.net.rfb.codec.ProtocolHandshakeHandler;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.handshaker.event.ServerInitEvent;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthEncoder;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthSecurityMessage;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.SecurityException;
import org.jfxvnc.net.rfb.render.DefaultProtocolConfiguration;
import org.junit.jupiter.api.Test;

class HandshakeAndSecurityTest {

  @Test
  void vncAuthEncoderEncrypts16ByteChallengeAndRejectsInvalidLength() {
    EmbeddedChannel channel = new EmbeddedChannel(new VncAuthEncoder());
    try {
      DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
      cfg.setPassword("secret");

      byte[] challenge = new byte[16];
      for (int i = 0; i < 16; i++) {
        challenge[i] = (byte) i;
      }
      VncAuthSecurityMessage msg = new VncAuthSecurityMessage(challenge);
      msg.setCredentials(cfg);

      assertTrue(channel.writeOutbound(msg));
      ByteBuf out = channel.readOutbound();
      assertEquals(16, out.readableBytes());
      out.release();

      // Invalid challenge length must fail
      VncAuthSecurityMessage bad = new VncAuthSecurityMessage(new byte[8]);
      bad.setCredentials(cfg);
      assertThrows(EncoderException.class, () -> channel.writeOutbound(bad));
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void rfb38HandshakeWithVncAuthSucceeds() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setVersion(ProtocolVersion.RFB_3_8);
    cfg.setSecurity(SecurityType.VNC_Auth);
    cfg.setPassword("secret");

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
      // 1) Server version
      channel.writeInbound(Unpooled.wrappedBuffer(ProtocolVersion.RFB_3_8.getBytes()));
      ByteBuf clientVer = channel.readOutbound();
      assertEquals("RFB 003.008\n", clientVer.toString(StandardCharsets.US_ASCII));
      clientVer.release();

      // 2) Server offers VNC_Auth (2)
      channel.writeInbound(
          Unpooled.wrappedBuffer(new byte[] {1, (byte) SecurityType.VNC_Auth.getType()}));
      ByteBuf chosenSec = channel.readOutbound();
      assertEquals(SecurityType.VNC_Auth.getType(), chosenSec.readUnsignedByte());
      chosenSec.release();

      // 3) Server sends 16-byte challenge
      channel.writeInbound(Unpooled.wrappedBuffer(new byte[16]));
      ByteBuf encrypted = channel.readOutbound();
      assertEquals(16, encrypted.readableBytes());
      encrypted.release();

      // 4) Server sends SecurityResult = 0 (OK)
      channel.writeInbound(Unpooled.buffer(4).writeInt(0));
      ByteBuf shared = channel.readOutbound();
      assertEquals(1, shared.readUnsignedByte());
      shared.release();

      // 5) Server sends ServerInit
      channel.writeInbound(buildServerInit(640, 480, "AuthTest"));
      ServerInitEvent init = assertInstanceOf(ServerInitEvent.class, channel.readInbound());
      assertEquals(640, init.frameBufferWidth());
      assertEquals(480, init.frameBufferHeight());
      assertEquals("AuthTest", init.serverName());
      assertTrue(states.contains(ProtocolState.HANDSHAKE_COMPLETE));
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void rfb38HandshakeAuthFailureReportsSecurityException() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setVersion(ProtocolVersion.RFB_3_8);
    cfg.setSecurity(SecurityType.VNC_Auth);
    cfg.setPassword("wrong");

    AtomicReference<Throwable> caught = new AtomicReference<>();
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new ProtocolHandshakeHandler(cfg),
            new ChannelInboundHandlerAdapter() {
              @Override
              public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                caught.set(cause);
              }
            });
    try {
      channel.writeInbound(Unpooled.wrappedBuffer(ProtocolVersion.RFB_3_8.getBytes()));
      ((ByteBuf) channel.readOutbound()).release();
      channel.writeInbound(
          Unpooled.wrappedBuffer(new byte[] {1, (byte) SecurityType.VNC_Auth.getType()}));
      ((ByteBuf) channel.readOutbound()).release();
      channel.writeInbound(Unpooled.wrappedBuffer(new byte[16]));
      ((ByteBuf) channel.readOutbound()).release();

      // SecurityResult = 1 + reason "Invalid password"
      byte[] reason = "Invalid password".getBytes(StandardCharsets.US_ASCII);
      ByteBuf fail = Unpooled.buffer(8 + reason.length);
      fail.writeInt(1).writeInt(reason.length).writeBytes(reason);
      channel.writeInbound(fail);

      SecurityException secEx = assertInstanceOf(SecurityException.class, caught.get());
      assertEquals(
          org.jfxvnc.net.rfb.exception.VncErrorCode.AUTH_FAILED_REASON, secEx.getErrorCode());
      assertEquals("Authentication failed: Invalid password", secEx.getMessage());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void rfb33HandshakeWithVncAuthSucceeds() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setVersion(ProtocolVersion.RFB_3_3);
    cfg.setSecurity(SecurityType.VNC_Auth);
    cfg.setPassword("pass33");

    EmbeddedChannel channel = new EmbeddedChannel(new ProtocolHandshakeHandler(cfg));
    try {
      // Server advertises 3.8, client downgrades to 3.3
      channel.writeInbound(Unpooled.wrappedBuffer(ProtocolVersion.RFB_3_8.getBytes()));
      ByteBuf clientVer = channel.readOutbound();
      assertEquals("RFB 003.003\n", clientVer.toString(StandardCharsets.US_ASCII));
      clientVer.release();

      // RFB 3.3 server sends 4-byte security type (2 = VNC_Auth) followed by 16-byte challenge
      ByteBuf secAndChallenge = Unpooled.buffer(20);
      secAndChallenge.writeInt(SecurityType.VNC_Auth.getType());
      secAndChallenge.writeZero(16);
      channel.writeInbound(secAndChallenge);

      ByteBuf response = channel.readOutbound();
      assertEquals(16, response.readableBytes());
      response.release();

      // SecurityResult = 0 (OK)
      channel.writeInbound(Unpooled.buffer(4).writeInt(0));
      ByteBuf shared = channel.readOutbound();
      assertEquals(1, shared.readUnsignedByte());
      shared.release();

      // ServerInit
      channel.writeInbound(buildServerInit(800, 600, "RFB33"));
      ServerInitEvent init = assertInstanceOf(ServerInitEvent.class, channel.readInbound());
      assertEquals("RFB33", init.serverName());
      assertEquals(800, init.frameBufferWidth());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void rfb38ZeroSecurityTypesFiresProtocolException() {
    DefaultProtocolConfiguration cfg = new DefaultProtocolConfiguration();
    cfg.setVersion(ProtocolVersion.RFB_3_8);

    AtomicReference<Throwable> caught = new AtomicReference<>();
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new ProtocolHandshakeHandler(cfg),
            new ChannelInboundHandlerAdapter() {
              @Override
              public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                caught.set(cause);
              }
            });
    try {
      channel.writeInbound(Unpooled.wrappedBuffer(ProtocolVersion.RFB_3_8.getBytes()));
      ((ByteBuf) channel.readOutbound()).release();

      byte[] reason = "Server busy".getBytes(StandardCharsets.US_ASCII);
      ByteBuf msg = Unpooled.buffer(5 + reason.length);
      msg.writeByte(0).writeInt(reason.length).writeBytes(reason);
      channel.writeInbound(msg);

      assertNotNull(caught.get());
      assertInstanceOf(ProtocolException.class, caught.get());
      assertEquals("Server busy", caught.get().getMessage());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  private static ByteBuf buildServerInit(int w, int h, String name) {
    byte[] nameBytes = name.getBytes(StandardCharsets.US_ASCII);
    ByteBuf init = Unpooled.buffer(24 + nameBytes.length);
    init.writeShort(w).writeShort(h);
    init.writeByte(32).writeByte(24).writeByte(0).writeByte(1);
    init.writeShort(255).writeShort(255).writeShort(255);
    init.writeByte(16).writeByte(8).writeByte(0).writeZero(3);
    init.writeInt(nameBytes.length).writeBytes(nameBytes);
    return init;
  }
}
