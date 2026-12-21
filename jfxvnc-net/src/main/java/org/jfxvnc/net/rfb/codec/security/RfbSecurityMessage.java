package org.jfxvnc.net.rfb.codec.security;

import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

public interface RfbSecurityMessage {

  SecurityType getSecurityType();

  void setCredentials(ProtocolConfiguration config);
}
