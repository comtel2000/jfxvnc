package org.jfxvnc.net.rfb.codec.security.ard;

import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.SecurityType;

public class AppleDhHandshaker extends RfbSecurityHandshaker {

  public AppleDhHandshaker(SecurityType securityType) {
    super(securityType);
  }

  @Override
  public RfbSecurityDecoder newSecurityDecoder() {
    return new AppleDhSecurityDecoder();
  }

  @Override
  public RfbSecurityEncoder newSecurityEncoder() {
    return new AppleDhSecurityEncoder();
  }
}
