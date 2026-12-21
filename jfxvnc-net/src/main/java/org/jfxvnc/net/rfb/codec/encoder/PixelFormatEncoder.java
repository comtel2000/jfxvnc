package org.jfxvnc.net.rfb.codec.encoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.PixelFormat;

public class PixelFormatEncoder extends MessageToByteEncoder<PixelFormat> {

  @Override
  protected void encode(ChannelHandlerContext ctx, PixelFormat pf, ByteBuf out) throws Exception {
    out.writeByte(ClientEventType.SET_PIXEL_FORMAT);
    out.writeZero(3); // padding
    out.writeByte(pf.bitPerPixel());
    out.writeByte(pf.depth());
    out.writeBoolean(pf.bigEndian());
    out.writeBoolean(pf.trueColor());
    out.writeShort(pf.redMax());
    out.writeShort(pf.greenMax());
    out.writeShort(pf.blueMax());
    out.writeByte(pf.redShift());
    out.writeByte(pf.greenShift());
    out.writeByte(pf.blueShift());
    out.writeZero(3); // padding

    ctx.pipeline().remove(this);
  }
}
