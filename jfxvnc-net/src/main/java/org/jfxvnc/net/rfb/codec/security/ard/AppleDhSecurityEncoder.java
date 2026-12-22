package org.jfxvnc.net.rfb.codec.security.ard;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;

/**
 * Encodes the client's Apple Diffie-Hellman ({@code 30}) authentication response:
 *
 * <ol>
 *   <li>Computes client DH public key {@code A = g^a mod N} and shared secret {@code S = B^a mod
 *       N}.
 *   <li>Derives AES-128 key {@code K = MD5(pad(S, keyLength))}.
 *   <li>Packs {@code username[64] || password[64]} (UTF-8, NUL-terminated, random-padded) and
 *       encrypts with {@code AES/ECB/NoPadding}.
 *   <li>Writes {@code ciphertext (128 bytes) || pad(A, keyLength)}.
 * </ol>
 */
public class AppleDhSecurityEncoder extends MessageToByteEncoder<AppleDhSecurityMessage>
    implements RfbSecurityEncoder {

  private static final int FIELD_LEN = 64;
  private static final int CREDENTIAL_BLOCK_LEN = FIELD_LEN * 2;
  private static final SecureRandom RANDOM = new SecureRandom();

  @Override
  protected void encode(ChannelHandlerContext ctx, AppleDhSecurityMessage msg, ByteBuf out)
      throws Exception {
    char[] password = msg.getPasswordChars();
    try {
      byte[] response =
          encryptCredentials(
              msg.getGenerator(),
              msg.getKeyLength(),
              msg.getPrime(),
              msg.getServerPublicKey(),
              msg.getUsername(),
              password);
      out.writeBytes(response);
    } finally {
      Arrays.fill(password, '\0');
    }
  }

  public static byte[] encryptCredentials(
      int generator,
      int keyLength,
      byte[] primeBytes,
      byte[] serverPubKeyBytes,
      String username,
      char[] password)
      throws AuthenticationException {
    byte[] plaintext = new byte[CREDENTIAL_BLOCK_LEN];
    byte[] sharedBytes = null;
    byte[] aesKey = null;
    ByteBuffer pwdEncoded = null;
    try {
      BigInteger g = BigInteger.valueOf(generator);
      BigInteger n = new BigInteger(1, primeBytes);
      BigInteger serverPub = new BigInteger(1, serverPubKeyBytes);

      byte[] privBytes = new byte[keyLength];
      RANDOM.nextBytes(privBytes);
      BigInteger priv = new BigInteger(1, privBytes);
      Arrays.fill(privBytes, (byte) 0);

      BigInteger clientPub = g.modPow(priv, n);
      BigInteger shared = serverPub.modPow(priv, n);

      byte[] clientPubPadded = toFixedLengthBigEndian(clientPub, keyLength);
      sharedBytes = toFixedLengthBigEndian(shared, keyLength);

      aesKey = MessageDigest.getInstance("MD5").digest(sharedBytes);

      RANDOM.nextBytes(plaintext);
      byte[] userBytes = (username != null ? username : "").getBytes(StandardCharsets.UTF_8);
      int userCopy = Math.min(userBytes.length, FIELD_LEN - 1);
      System.arraycopy(userBytes, 0, plaintext, 0, userCopy);
      plaintext[userCopy] = 0;

      pwdEncoded =
          StandardCharsets.UTF_8.encode(CharBuffer.wrap(password != null ? password : new char[0]));
      int pwdCopy = Math.min(pwdEncoded.remaining(), FIELD_LEN - 1);
      System.arraycopy(
          pwdEncoded.array(),
          pwdEncoded.arrayOffset() + pwdEncoded.position(),
          plaintext,
          FIELD_LEN,
          pwdCopy);
      plaintext[FIELD_LEN + pwdCopy] = 0;

      Cipher cipher = Cipher.getInstance("AES/ECB/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"));
      byte[] ciphertext = cipher.doFinal(plaintext);

      byte[] response = new byte[CREDENTIAL_BLOCK_LEN + keyLength];
      System.arraycopy(ciphertext, 0, response, 0, CREDENTIAL_BLOCK_LEN);
      System.arraycopy(clientPubPadded, 0, response, CREDENTIAL_BLOCK_LEN, keyLength);
      return response;
    } catch (Exception e) {
      throw new AuthenticationException(VncErrorCode.AUTH_ENCRYPTION_FAILED, e);
    } finally {
      Arrays.fill(plaintext, (byte) 0);
      if (sharedBytes != null) {
        Arrays.fill(sharedBytes, (byte) 0);
      }
      if (aesKey != null) {
        Arrays.fill(aesKey, (byte) 0);
      }
      if (pwdEncoded != null && pwdEncoded.hasArray()) {
        Arrays.fill(pwdEncoded.array(), (byte) 0);
      }
    }
  }

  static byte[] toFixedLengthBigEndian(BigInteger value, int length) {
    byte[] raw = value.toByteArray();
    byte[] out = new byte[length];
    if (raw.length == length) {
      System.arraycopy(raw, 0, out, 0, length);
    } else if (raw.length > length) {
      System.arraycopy(raw, raw.length - length, out, 0, length);
    } else {
      System.arraycopy(raw, 0, out, length - raw.length, raw.length);
    }
    return out;
  }
}
