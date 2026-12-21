package org.jfxvnc.net.rfb.codec.encoder;

/**
 * RFB {@code SetDesktopSize} (message type {@code 251}) client request to resize the remote
 * desktop.
 */
public record SetDesktopSizeEvent(int width, int height, int screenId, int flags)
    implements InputEvent {

  public SetDesktopSizeEvent(int width, int height) {
    this(width, height, 0, 0);
  }
}
