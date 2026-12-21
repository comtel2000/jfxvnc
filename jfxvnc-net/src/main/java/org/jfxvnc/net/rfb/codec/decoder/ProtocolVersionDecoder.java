package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;

public class ProtocolVersionDecoder extends ByteToMessageDecoder {

  protected final Charset ASCII = StandardCharsets.US_ASCII;

  private final int length = 12;

  public ProtocolVersionDecoder() {
    setSingleDecode(true);
  }

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!in.isReadable(length)) {
      return;
    }
    byte[] rfb = new byte[length];
    in.readBytes(rfb);
    String rfbVersion = new String(rfb, ASCII);
    out.add(new ProtocolVersion(rfbVersion));
    ctx.pipeline().remove(this);
  }
}
