package org.jfxvnc.net.rfb.codec.security.vencrypt;

import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

public class VeNCryptHandshaker extends RfbSecurityHandshaker {

  private final ProtocolConfiguration config;

  public VeNCryptHandshaker(SecurityType securityType) {
    this(securityType, null);
  }

  public VeNCryptHandshaker(SecurityType securityType, ProtocolConfiguration config) {
    super(securityType);
    this.config = config;
  }

  @Override
  public RfbSecurityDecoder newSecurityDecoder() {
    return new VeNCryptDecoder(config);
  }

  @Override
  public RfbSecurityEncoder newSecurityEncoder() {
    return new VeNCryptEncoder();
  }
}
