package org.jfxvnc.net.rfb.codec.security.tls;

import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityHandshaker;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

public class TlsSecurityHandshaker extends RfbSecurityHandshaker {

  private final ProtocolConfiguration config;

  public TlsSecurityHandshaker(SecurityType securityType) {
    this(securityType, null);
  }

  public TlsSecurityHandshaker(SecurityType securityType, ProtocolConfiguration config) {
    super(securityType);
    this.config = config;
  }

  @Override
  public RfbSecurityDecoder newSecurityDecoder() {
    return new TlsSecurityDecoder(config);
  }

  @Override
  public RfbSecurityEncoder newSecurityEncoder() {
    return new TlsSecurityEncoder();
  }
}
