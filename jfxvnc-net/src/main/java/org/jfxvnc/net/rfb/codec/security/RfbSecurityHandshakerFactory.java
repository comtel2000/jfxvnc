package org.jfxvnc.net.rfb.codec.security;

import org.jfxvnc.net.rfb.codec.security.ard.AppleDhHandshaker;
import org.jfxvnc.net.rfb.codec.security.tight.TightSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.vencrypt.VeNCryptHandshaker;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthHandshaker;

public class RfbSecurityHandshakerFactory {

  public RfbSecurityHandshakerFactory() {}

  public RfbSecurityHandshaker newRfbSecurityHandshaker(SecurityType securityType) {
    return switch (securityType) {
      case VNC_Auth -> new VncAuthHandshaker(securityType);
      case Tight -> new TightSecurityHandshaker(securityType);
      case VeNCrypt -> new VeNCryptHandshaker(securityType);
      case APPLE_DH -> new AppleDhHandshaker(securityType);
      default -> null;
    };
  }
}
