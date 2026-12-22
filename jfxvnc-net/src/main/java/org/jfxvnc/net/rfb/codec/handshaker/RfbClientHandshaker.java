package org.jfxvnc.net.rfb.codec.handshaker;

import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jfxvnc.net.rfb.codec.ProtocolHandshakeHandler;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class RfbClientHandshaker {

  private static Logger logger = LoggerFactory.getLogger(RfbClientHandshaker.class);

  public abstract RfbClientDecoder newRfbClientDecoder();

  public abstract RfbClientEncoder newRfbClientEncoder();

  private AtomicBoolean handshakeComplete = new AtomicBoolean(false);

  private final ProtocolVersion version;

  public RfbClientHandshaker(ProtocolVersion version) {
    this.version = version;
  }

  public ProtocolVersion getVersion() {
    return version;
  }

  public boolean isHandshakeComplete() {
    return handshakeComplete.get();
  }

  private void setHandshakeComplete() {
    handshakeComplete.set(true);
  }

  public ChannelFuture handshake(Channel channel) {
    return handshake(channel, channel.newPromise());
  }

  public final ChannelFuture handshake(Channel channel, final ChannelPromise promise) {

    channel
        .writeAndFlush(Unpooled.wrappedBuffer(version.getBytes()))
        .addListener((ChannelFuture future) -> {
          if (!future.isSuccess()) {
            promise.setFailure(future.cause());
            return;
          }

          ChannelPipeline p = future.channel().pipeline();
          ChannelHandlerContext ctx = p.context(ProtocolHandshakeHandler.class);
          p.addBefore(ctx.name(), "rfb-handshake-decoder", newRfbClientDecoder());
          p.addBefore(ctx.name(), "rfb-handshake-encoder", newRfbClientEncoder());
          promise.setSuccess();
        });
    return promise;
  }

  public final void finishHandshake(Channel channel, ProtocolVersion response) {
    setHandshakeComplete();

    ChannelPipeline p = channel.pipeline();
    p.remove("rfb-handshake-decoder");
    p.remove("rfb-handshake-encoder");

    logger.debug("server {} - client {}", version, response);
  }
}
