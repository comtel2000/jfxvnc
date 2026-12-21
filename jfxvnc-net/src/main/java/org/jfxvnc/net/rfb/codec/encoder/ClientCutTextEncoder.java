package org.jfxvnc.net.rfb.codec.encoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jfxvnc.net.rfb.codec.ClientEventType;

public class ClientCutTextEncoder extends MessageToMessageEncoder<ClientCutText> {

  @Override
  protected void encode(ChannelHandlerContext ctx, ClientCutText msg, List<Object> out)
      throws Exception {
    byte[] text = msg.text().getBytes(StandardCharsets.ISO_8859_1);
    ByteBuf buf = ctx.alloc().buffer(8 + text.length);
    buf.writeByte(ClientEventType.CLIENT_CUT_TEXT);
    buf.writeZero(3);
    buf.writeInt(text.length);
    buf.writeBytes(text);

    out.add(buf);
  }
}
