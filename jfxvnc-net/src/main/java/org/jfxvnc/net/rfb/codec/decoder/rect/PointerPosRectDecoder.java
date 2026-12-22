package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.decoder.PointerPosEvent;

/** Decodes RFB {@code PointerPos} ({@code -232}) pseudo-encoding (no payload bytes). */
public class PointerPosRectDecoder implements FrameRectDecoder {

  private FrameRect rect;

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    out.add(new PointerPosEvent(rect.x(), rect.y()));
    return true;
  }
}
