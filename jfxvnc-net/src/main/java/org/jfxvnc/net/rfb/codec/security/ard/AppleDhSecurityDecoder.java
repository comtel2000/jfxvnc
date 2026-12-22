package org.jfxvnc.net.rfb.codec.security.ard;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ReplayingDecoder;
import java.util.List;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;

/**
 * Decodes the server's Apple Diffie-Hellman ({@code 30}) challenge: {@code u16 generator}, {@code
 * u16 keyLength}, {@code byte[keyLength] prime}, {@code byte[keyLength] serverPublicKey}.
 */
public class AppleDhSecurityDecoder extends ReplayingDecoder<Void> implements RfbSecurityDecoder {

  private static final int MAX_KEY_LENGTH = 1024;

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    int generator = in.readUnsignedShort();
    int keyLength = in.readUnsignedShort();
    if (keyLength <= 0 || keyLength > MAX_KEY_LENGTH) {
      throw new AuthenticationException(VncErrorCode.AUTH_INVALID_CHALLENGE, keyLength);
    }
    byte[] prime = new byte[keyLength];
    in.readBytes(prime);
    byte[] serverPubKey = new byte[keyLength];
    in.readBytes(serverPubKey);
    out.add(new AppleDhSecurityMessage(generator, keyLength, prime, serverPubKey));
  }
}
