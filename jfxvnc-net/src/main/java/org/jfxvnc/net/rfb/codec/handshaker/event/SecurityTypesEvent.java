package org.jfxvnc.net.rfb.codec.handshaker.event;

import java.util.Arrays;
import org.jfxvnc.net.rfb.codec.security.SecurityType;

public record SecurityTypesEvent(boolean response, SecurityType... securityTypes)
    implements HandshakeEvent {

  @Override
  public String toString() {
    return "SecurityTypesEvent[response="
        + response
        + ", securityTypes="
        + Arrays.toString(securityTypes)
        + "]";
  }
}
