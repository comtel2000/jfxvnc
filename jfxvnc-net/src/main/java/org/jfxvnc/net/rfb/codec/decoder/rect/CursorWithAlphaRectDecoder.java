package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;

/**
 * Decodes the RFB {@code CursorWithAlpha} ({@code -314}) pseudo-encoding: {@code s32 encoding}
 * ({@code 0} = Raw) followed by {@code width * height} premultiplied RGBA pixels (4 bytes/pixel),
 * un-premultiplied into straight ARGB32 integers for {@link CursorImageRect}.
 */
public class CursorWithAlphaRectDecoder implements FrameRectDecoder {

  private FrameRect rect;

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    int width = rect.width();
    int height = rect.height();
    int pixelCount = width * height;
    int pixelBytes = pixelCount * 4;

    if (!in.isReadable(4 + pixelBytes)) {
      return false;
    }

    int encoding = in.readInt();
    if (encoding != Encoding.RAW.getType()) {
      throw new ProtocolException(
          VncErrorCode.PROTOCOL_UNSUPPORTED_ENCODING, "CursorWithAlpha sub-encoding " + encoding);
    }

    ByteBuf argb = ctx.alloc().buffer(pixelBytes, pixelBytes);
    for (int i = 0; i < pixelCount; i++) {
      int r = in.readUnsignedByte();
      int g = in.readUnsignedByte();
      int b = in.readUnsignedByte();
      int a = in.readUnsignedByte();
      if (a == 0) {
        argb.writeInt(0);
      } else if (a == 255) {
        argb.writeInt(0xFF000000 | (r << 16) | (g << 8) | b);
      } else {
        int sr = Math.min(255, (r * 255) / a);
        int sg = Math.min(255, (g * 255) / a);
        int sb = Math.min(255, (b * 255) / a);
        argb.writeInt((a << 24) | (sr << 16) | (sg << 8) | sb);
      }
    }

    out.add(new CursorImageRect(rect.x(), rect.y(), width, height, argb));
    return true;
  }
}
