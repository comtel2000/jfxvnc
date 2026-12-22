package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.encoder.QemuExtendedKeyEvent;

/**
 * Handles the zero-payload {@code QEMUExtendedKeyEvent} ({@code -258}) pseudo-encoding rectangle
 * sent by the server to confirm support for QEMU extended key events (client message {@code 255}).
 */
public class QemuExtendedKeyEventDecoder implements FrameRectDecoder {

  @Override
  public void setRect(FrameRect rect) {}

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
    ctx.fireUserEventTriggered(QemuExtendedKeyEvent.SUPPORTED);
    return true;
  }
}
