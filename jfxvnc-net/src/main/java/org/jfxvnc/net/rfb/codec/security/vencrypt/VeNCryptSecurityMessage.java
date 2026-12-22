package org.jfxvnc.net.rfb.codec.security.vencrypt;

import org.jfxvnc.net.rfb.codec.security.RfbSecurityMessage;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

public class VeNCryptSecurityMessage implements RfbSecurityMessage {

  private final VeNCryptSubType subType;
  private final byte[] vncChallenge;
  private ProtocolConfiguration config;

  public VeNCryptSecurityMessage(VeNCryptSubType subType, byte[] vncChallenge) {
    this.subType = subType;
    this.vncChallenge = vncChallenge;
  }

  public VeNCryptSubType getSubType() {
    return subType;
  }

  public byte[] getVncChallenge() {
    return vncChallenge;
  }

  public String getUsername() {
    return config != null ? config.resolveUsername() : "";
  }

  public String getPassword() {
    return config != null ? config.resolvePassword() : "";
  }

  public char[] getPasswordChars() {
    return config != null ? config.resolvePasswordChars() : new char[0];
  }

  @Override
  public SecurityType getSecurityType() {
    return SecurityType.VeNCrypt;
  }

  @Override
  public void setCredentials(ProtocolConfiguration config) {
    this.config = config;
  }
}
