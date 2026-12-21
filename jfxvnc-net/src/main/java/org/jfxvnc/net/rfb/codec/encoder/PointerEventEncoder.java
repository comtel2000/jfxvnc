package org.jfxvnc.net.rfb.codec.encoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import org.jfxvnc.net.rfb.codec.ClientEventType;

public class PointerEventEncoder extends MessageToByteEncoder<PointerEvent> {

  @Override
  protected void encode(ChannelHandlerContext ctx, PointerEvent msg, ByteBuf out) throws Exception {
    out.writeByte(ClientEventType.POINTER_EVENT);
    out.writeByte(msg.buttonMask());
    out.writeShort(msg.xPos());
    out.writeShort(msg.yPos());
  }
}
