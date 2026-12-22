package org.jfxvnc.net.rfb.codec.security;

import org.jfxvnc.net.rfb.codec.security.ard.AppleDhHandshaker;
import org.jfxvnc.net.rfb.codec.security.tight.TightSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.tls.TlsSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.vencrypt.VeNCryptHandshaker;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthHandshaker;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

public class RfbSecurityHandshakerFactory {

  public RfbSecurityHandshakerFactory() {}

  public RfbSecurityHandshaker newRfbSecurityHandshaker(SecurityType securityType) {
    return newRfbSecurityHandshaker(securityType, null);
  }

  public RfbSecurityHandshaker newRfbSecurityHandshaker(
      SecurityType securityType, ProtocolConfiguration config) {
    return switch (securityType) {
      case VNC_Auth -> new VncAuthHandshaker(securityType);
      case Tight -> new TightSecurityHandshaker(securityType);
      case TLS -> new TlsSecurityHandshaker(securityType, config);
      case VeNCrypt -> new VeNCryptHandshaker(securityType, config);
      case APPLE_DH -> new AppleDhHandshaker(securityType);
      default -> null;
    };
  }
}
