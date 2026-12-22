package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.decoder.QemuPointerMotionChangeEvent;

/** Decodes QEMU Pointer Motion Change ({@code -257}) pseudo-encoding (no payload bytes). */
public class QemuPointerMotionChangeRectDecoder implements FrameRectDecoder {

  private FrameRect rect;

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    out.add(new QemuPointerMotionChangeEvent(rect.x() != 0));
    return true;
  }
}
