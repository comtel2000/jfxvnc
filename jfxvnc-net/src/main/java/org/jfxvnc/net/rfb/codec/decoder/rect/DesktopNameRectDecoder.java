package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jfxvnc.net.rfb.codec.decoder.DesktopNameEvent;

/**
 * Decodes the RFB {@code DesktopName} ({@code -307}) pseudo-encoding rectangle ({@code u32 length}
 * followed by UTF-8 name bytes) and emits a {@link DesktopNameEvent}.
 */
public class DesktopNameRectDecoder implements FrameRectDecoder {

  @Override
  public void setRect(FrameRect rect) {}

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    if (!in.isReadable(4)) {
      return false;
    }
    in.markReaderIndex();
    int len = in.readInt();
    if (len < 0 || !in.isReadable(len)) {
      in.resetReaderIndex();
      return false;
    }
    byte[] bytes = new byte[len];
    in.readBytes(bytes);
    out.add(new DesktopNameEvent(new String(bytes, StandardCharsets.UTF_8)));
    return true;
  }
}
