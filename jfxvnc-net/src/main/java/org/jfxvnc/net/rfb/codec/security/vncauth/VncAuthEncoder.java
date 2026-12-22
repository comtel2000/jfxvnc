package org.jfxvnc.net.rfb.codec.security.vncauth;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import java.security.spec.KeySpec;
import java.util.Arrays;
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
    char[] password = msg.getPasswordChars();
    try {
      byte[] enc = encryptVncPassword(msg.getChallenge(), password);
      logger.debug("VNC Auth encrypted ({} bytes)", enc.length);
      out.writeBytes(enc);
    } finally {
      Arrays.fill(password, '\0');
    }
  }

  public static byte[] encryptVncPassword(byte[] challenge, String password)
      throws AuthenticationException {
    char[] chars = password != null ? password.toCharArray() : new char[0];
    try {
      return encryptVncPassword(challenge, chars);
    } finally {
      Arrays.fill(chars, '\0');
    }
  }

  public static byte[] encryptVncPassword(byte[] challenge, char[] password)
      throws AuthenticationException {
    if (challenge == null || challenge.length != 16) {
      throw new AuthenticationException(
          VncErrorCode.AUTH_INVALID_CHALLENGE, challenge != null ? challenge.length : 0);
    }
    byte[] keyBytes = new byte[DESKeySpec.DES_KEY_LEN];
    try {
      int len = password != null ? password.length : 0;
      for (int i = 0; i < keyBytes.length; i++) {
        byte ascii = i < len ? (byte) (password[i] < 128 ? password[i] : '?') : 0;
        keyBytes[i] = i < len ? reverseBitsByte(ascii) : 0;
      }

      KeySpec desKeySpec = new DESKeySpec(keyBytes);
      SecretKeyFactory secretKeyFactory = SecretKeyFactory.getInstance("DES");
      SecretKey secretKey = secretKeyFactory.generateSecret(desKeySpec);
      Cipher cipher = Cipher.getInstance("DES/ECB/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, secretKey);

      return cipher.doFinal(challenge);

    } catch (Exception e) {
      throw new AuthenticationException(VncErrorCode.AUTH_ENCRYPTION_FAILED, e);
    } finally {
      Arrays.fill(keyBytes, (byte) 0);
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
