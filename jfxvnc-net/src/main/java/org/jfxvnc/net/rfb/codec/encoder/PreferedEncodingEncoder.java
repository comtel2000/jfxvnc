package org.jfxvnc.net.rfb.codec.encoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.Encoding;

public class PreferedEncodingEncoder extends MessageToByteEncoder<PreferedEncoding> {

  @Override
  protected void encode(ChannelHandlerContext ctx, PreferedEncoding enc, ByteBuf out)
      throws Exception {
    Encoding[] encodings = enc.encodings();
    int[] extra = enc.extraEncodingCodes();
    out.writeByte(ClientEventType.SET_ENCODINGS);
    out.writeZero(1); // padding
    out.writeShort(encodings.length + extra.length);
    for (Encoding e : encodings) {
      out.writeInt(e.getType());
    }
    for (int code : extra) {
      out.writeInt(code);
    }

    ctx.pipeline().remove(this);
  }
}
