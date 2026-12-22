package org.jfxvnc.net.rfb.codec.security.tight;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthEncoder;

public class TightSecurityEncoder extends MessageToByteEncoder<TightSecurityMessage>
    implements RfbSecurityEncoder {

  @Override
  protected void encode(ChannelHandlerContext ctx, TightSecurityMessage msg, ByteBuf out)
      throws Exception {
    byte[] response = VncAuthEncoder.encryptVncPassword(msg.getChallenge(), msg.getPassword());
    out.writeBytes(response);
  }
}
