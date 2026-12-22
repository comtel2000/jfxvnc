package org.jfxvnc.net.rfb.codec.encoder;

/** RFB {@code Fence} (message type {@code 248}) synchronization message. */
public record FenceEvent(int flags, byte[] payload) implements InputEvent {
  public FenceEvent {
    payload = payload != null ? payload : new byte[0];
  }
}
