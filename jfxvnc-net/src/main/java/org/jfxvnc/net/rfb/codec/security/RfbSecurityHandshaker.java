package org.jfxvnc.net.rfb.codec.security;

import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jfxvnc.net.rfb.codec.handshaker.RfbClientDecoder;
import org.jfxvnc.net.rfb.codec.handshaker.RfbClientEncoder;

public abstract class RfbSecurityHandshaker {

  public abstract RfbSecurityDecoder newSecurityDecoder();

  public abstract RfbSecurityEncoder newSecurityEncoder();

  private AtomicBoolean handshakeComplete = new AtomicBoolean(false);

  private final SecurityType securityType;

  public RfbSecurityHandshaker(SecurityType securityType) {
    this.securityType = securityType;
  }

  public boolean isHandshakeComplete() {
    return handshakeComplete.get();
  }

  private void setHandshakeComplete() {
    handshakeComplete.set(true);
  }

  public ChannelFuture handshake(Channel channel, boolean sendResponse) {
    return handshake(channel, sendResponse, channel.newPromise());
  }

  public final ChannelFuture handshake(
      Channel channel, boolean sendResponse, ChannelPromise promise) {
    ChannelPipeline p = channel.pipeline();
    ChannelHandlerContext ctx = p.context(RfbClientDecoder.class);
    p.addBefore(ctx.name(), "rfb-security-decoder", newSecurityDecoder());

    ChannelHandlerContext ctx2 = p.context(RfbClientEncoder.class);
    p.addBefore(ctx2.name(), "rfb-security-encoder", newSecurityEncoder());
    if (!sendResponse) {
      return promise.setSuccess();
    }
    channel.writeAndFlush(Unpooled.buffer(1).writeByte(securityType.getType()), promise);
    return promise;
  }

  public final void finishHandshake(Channel channel, RfbSecurityMessage message) {
    setHandshakeComplete();

    ChannelPipeline p = channel.pipeline();
    if (p.get("rfb-security-decoder") != null) {
      p.remove("rfb-security-decoder");
    }
    if (p.get("rfb-security-encoder") != null) {
      p.remove("rfb-security-encoder");
    }
  }
}
