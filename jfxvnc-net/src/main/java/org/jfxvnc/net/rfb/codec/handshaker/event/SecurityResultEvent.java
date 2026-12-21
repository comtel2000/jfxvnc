package org.jfxvnc.net.rfb.codec.handshaker.event;

public record SecurityResultEvent(boolean passed, Throwable throwable) implements HandshakeEvent {

  public SecurityResultEvent(boolean passed) {
    this(passed, null);
  }
}
