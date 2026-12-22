package org.jfxvnc.net.rfb.codec.security.vencrypt;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthEncoder;

public class VeNCryptEncoder extends MessageToByteEncoder<VeNCryptSecurityMessage>
    implements RfbSecurityEncoder {

  @Override
  protected void encode(ChannelHandlerContext ctx, VeNCryptSecurityMessage msg, ByteBuf out)
      throws Exception {
    if (msg.getSubType().usesVncAuth()) {
      char[] password = msg.getPasswordChars();
      try {
        byte[] response = VncAuthEncoder.encryptVncPassword(msg.getVncChallenge(), password);
        out.writeBytes(response);
      } finally {
        Arrays.fill(password, '\0');
      }
      return;
    }
    if (msg.getSubType().usesPlainAuth()) {
      byte[] userBytes = msg.getUsername().getBytes(StandardCharsets.UTF_8);
      char[] password = msg.getPasswordChars();
      ByteBuffer encoded = null;
      try {
        encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password));
        int passLen = encoded.remaining();
        out.writeInt(userBytes.length);
        out.writeInt(passLen);
        out.writeBytes(userBytes);
        out.writeBytes(encoded.array(), encoded.arrayOffset() + encoded.position(), passLen);
      } finally {
        Arrays.fill(password, '\0');
        if (encoded != null && encoded.hasArray()) {
          Arrays.fill(encoded.array(), (byte) 0);
        }
      }
    }
  }
}
