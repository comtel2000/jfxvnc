package org.jfxvnc.net.rfb.codec.security.tight;

import org.jfxvnc.net.rfb.codec.security.RfbSecurityMessage;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

public class TightSecurityMessage implements RfbSecurityMessage {

  private final byte[] challenge;
  private ProtocolConfiguration config;

  public TightSecurityMessage(byte[] challenge) {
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
    return SecurityType.Tight;
  }

  @Override
  public void setCredentials(ProtocolConfiguration config) {
    this.config = config;
  }
}
