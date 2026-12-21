package org.jfxvnc.net.rfb.codec.security;

import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthHandshaker;

public class RfbSecurityHandshakerFactory {

  public RfbSecurityHandshakerFactory() {}

  public RfbSecurityHandshaker newRfbSecurityHandshaker(SecurityType securityType) {

    if (securityType == SecurityType.VNC_Auth) {
      return new VncAuthHandshaker(securityType);
    }

    return null;
  }
}
