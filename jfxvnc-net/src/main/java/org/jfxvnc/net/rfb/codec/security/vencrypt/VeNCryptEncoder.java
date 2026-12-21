package org.jfxvnc.net.rfb.codec.security.vencrypt;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import java.nio.charset.StandardCharsets;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthEncoder;

public class VeNCryptEncoder extends MessageToByteEncoder<VeNCryptSecurityMessage>
    implements RfbSecurityEncoder {

  @Override
  protected void encode(ChannelHandlerContext ctx, VeNCryptSecurityMessage msg, ByteBuf out)
      throws Exception {
    if (msg.getSubType().usesVncAuth()) {
      byte[] response = VncAuthEncoder.encryptVncPassword(msg.getVncChallenge(), msg.getPassword());
      out.writeBytes(response);
      return;
    }
    if (msg.getSubType().usesPlainAuth()) {
      byte[] userBytes = msg.getUsername().getBytes(StandardCharsets.UTF_8);
      byte[] passBytes = msg.getPassword().getBytes(StandardCharsets.UTF_8);
      out.writeInt(userBytes.length);
      out.writeInt(passBytes.length);
      out.writeBytes(userBytes);
      out.writeBytes(passBytes);
    }
  }
}
