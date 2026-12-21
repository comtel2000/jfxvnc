package org.jfxvnc.net.rfb.codec.encoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import java.util.Arrays;
import org.jfxvnc.net.rfb.codec.ClientEventType;

public class PreferedEncodingEncoder extends MessageToByteEncoder<PreferedEncoding> {

  @Override
  protected void encode(ChannelHandlerContext ctx, PreferedEncoding enc, ByteBuf out)
      throws Exception {
    out.writeByte(ClientEventType.SET_ENCODINGS);
    out.writeZero(1); // padding
    out.writeShort(enc.encodings().length);
    Arrays.stream(enc.encodings()).forEach(e -> out.writeInt(e.getType()));

    ctx.pipeline().remove(this);
  }
}
