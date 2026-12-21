package org.jfxvnc.net.rfb.codec.encoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import org.jfxvnc.net.rfb.codec.ClientEventType;

public class KeyButtonEventEncoder extends MessageToByteEncoder<KeyButtonEvent> {

  @Override
  protected void encode(ChannelHandlerContext ctx, KeyButtonEvent msg, ByteBuf out)
      throws Exception {
    out.writeByte(ClientEventType.KEY_EVENT);
    out.writeBoolean(msg.isDown());
    out.writeZero(2);
    out.writeInt(msg.key());
  }
}
