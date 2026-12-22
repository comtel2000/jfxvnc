package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.decoder.QemuLedStateEvent;

/** Decodes QEMU LED State ({@code -261}) pseudo-encoding (1-byte bitmask payload). */
public class QemuLedStateRectDecoder implements FrameRectDecoder {

  @Override
  public void setRect(FrameRect rect) {}

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    if (!in.isReadable(1)) {
      return false;
    }
    int state = in.readUnsignedByte();
    out.add(new QemuLedStateEvent(state));
    return true;
  }
}
