package org.jfxvnc.net.rfb.codec.handshaker;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import org.jfxvnc.net.rfb.codec.handshaker.event.HandshakeEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.SharedEvent;

public class RfbClient33Encoder extends MessageToByteEncoder<HandshakeEvent>
    implements RfbClientEncoder {

  @Override
  protected void encode(ChannelHandlerContext ctx, HandshakeEvent msg, ByteBuf out)
      throws Exception {
    if (msg instanceof SharedEvent(boolean shared)) {
      out.writeBoolean(shared);
    }
  }
}
