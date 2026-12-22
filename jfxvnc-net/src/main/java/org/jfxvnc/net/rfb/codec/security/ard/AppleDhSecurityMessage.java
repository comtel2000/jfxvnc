package org.jfxvnc.net.rfb.codec.security.ard;

import org.jfxvnc.net.rfb.codec.security.RfbSecurityMessage;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

/**
 * Apple Diffie-Hellman (ARD / macOS Screen Sharing, security type {@code 30}) handshake challenge
 * received from the server: generator, key length, modulus prime, and server DH public key.
 */
public class AppleDhSecurityMessage implements RfbSecurityMessage {

  private final int generator;
  private final int keyLength;
  private final byte[] prime;
  private final byte[] serverPublicKey;
  private ProtocolConfiguration config;

  public AppleDhSecurityMessage(
      int generator, int keyLength, byte[] prime, byte[] serverPublicKey) {
    this.generator = generator;
    this.keyLength = keyLength;
    this.prime = prime;
    this.serverPublicKey = serverPublicKey;
  }

  public int getGenerator() {
    return generator;
  }

  public int getKeyLength() {
    return keyLength;
  }

  public byte[] getPrime() {
    return prime;
  }

  public byte[] getServerPublicKey() {
    return serverPublicKey;
  }

  public String getUsername() {
    return config != null ? config.resolveUsername() : "";
  }

  public char[] getPasswordChars() {
    return config != null ? config.resolvePasswordChars() : new char[0];
  }

  @Override
  public SecurityType getSecurityType() {
    return SecurityType.APPLE_DH;
  }

  @Override
  public void setCredentials(ProtocolConfiguration config) {
    this.config = config;
  }
}
