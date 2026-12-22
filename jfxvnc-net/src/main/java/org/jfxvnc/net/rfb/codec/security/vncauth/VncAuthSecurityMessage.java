package org.jfxvnc.net.rfb.codec.security.vncauth;

import java.util.Arrays;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityMessage;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

public class VncAuthSecurityMessage implements RfbSecurityMessage {

  private final byte[] challenge;
  private byte[] password;
  private ProtocolConfiguration config;

  public VncAuthSecurityMessage(byte[] challenge) {
    this.challenge = challenge;
  }

  public byte[] getChallenge() {
    return challenge;
  }

  public String getPassword() {
    return config != null ? config.resolvePassword() : "";
  }

  public char[] getPasswordChars() {
    return config != null ? config.resolvePasswordChars() : new char[0];
  }

  @Override
  public SecurityType getSecurityType() {
    return SecurityType.VNC_Auth;
  }

  @Override
  public String toString() {
    return "VncAuthSecurityMessage [challenge="
        + Arrays.toString(challenge)
        + ", password="
        + Arrays.toString(password)
        + "]";
  }

  @Override
  public void setCredentials(ProtocolConfiguration config) {
    this.config = config;
  }
}
