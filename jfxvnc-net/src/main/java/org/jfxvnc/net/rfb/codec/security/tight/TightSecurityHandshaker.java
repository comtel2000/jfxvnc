package org.jfxvnc.net.rfb.codec.security.tight;

import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.SecurityType;

public class TightSecurityHandshaker extends RfbSecurityHandshaker {

  public TightSecurityHandshaker(SecurityType securityType) {
    super(securityType);
  }

  @Override
  public RfbSecurityDecoder newSecurityDecoder() {
    return new TightSecurityDecoder();
  }

  @Override
  public RfbSecurityEncoder newSecurityEncoder() {
    return new TightSecurityEncoder();
  }
}
