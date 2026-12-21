package org.jfxvnc.net.rfb.codec.security.vencrypt;

import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.SecurityType;

public class VeNCryptHandshaker extends RfbSecurityHandshaker {

  public VeNCryptHandshaker(SecurityType securityType) {
    super(securityType);
  }

  @Override
  public RfbSecurityDecoder newSecurityDecoder() {
    return new VeNCryptDecoder();
  }

  @Override
  public RfbSecurityEncoder newSecurityEncoder() {
    return new VeNCryptEncoder();
  }
}
