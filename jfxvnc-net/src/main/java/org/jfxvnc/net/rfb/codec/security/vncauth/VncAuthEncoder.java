package org.jfxvnc.net.rfb.codec.security.vncauth;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import java.nio.charset.StandardCharsets;
import java.security.spec.KeySpec;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.DESKeySpec;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VncAuthEncoder extends MessageToByteEncoder<VncAuthSecurityMessage>
    implements RfbSecurityEncoder {

  private static Logger logger = LoggerFactory.getLogger(VncAuthEncoder.class);

  @Override
  protected void encode(ChannelHandlerContext ctx, VncAuthSecurityMessage msg, ByteBuf out)
      throws Exception {
    byte[] enc = encryptVncPassword(msg.getChallenge(), msg.getPassword());
    logger.debug("VNC Auth encrypted ({} bytes)", enc.length);
    out.writeBytes(enc);
  }

  public static byte[] encryptVncPassword(byte[] challenge, String password)
      throws AuthenticationException {
    if (challenge == null || challenge.length != 16) {
      throw new AuthenticationException(
          VncErrorCode.AUTH_INVALID_CHALLENGE, challenge != null ? challenge.length : 0);
    }
    try {
      byte[] keyBytes = new byte[DESKeySpec.DES_KEY_LEN];
      byte[] pwdBytes =
          String.valueOf(password != null ? password : "").getBytes(StandardCharsets.US_ASCII);

      for (int i = 0; i < keyBytes.length; i++) {
        keyBytes[i] = i < pwdBytes.length ? reverseBitsByte(pwdBytes[i]) : 0;
      }

      KeySpec desKeySpec = new DESKeySpec(keyBytes);
      SecretKeyFactory secretKeyFactory = SecretKeyFactory.getInstance("DES");
      SecretKey secretKey = secretKeyFactory.generateSecret(desKeySpec);
      Cipher cipher = Cipher.getInstance("DES/ECB/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, secretKey);

      return cipher.doFinal(challenge);

    } catch (Exception e) {
      throw new AuthenticationException(VncErrorCode.AUTH_ENCRYPTION_FAILED, e);
    }
  }

  private static byte reverseBitsByte(byte b) {
    byte f = 0;
    for (int position = 7; position >= 0; position--) {
      f += ((b & 1) << position);
      b >>= 1;
    }
    return f;
  }
}
