package org.jfxvnc.net.rfb.codec.encoder;

/**
 * RFB {@code xvp} client power-control message (message type {@code 250}).
 *
 * @param version xvp protocol version (typically {@code 1})
 * @param code {@link #CODE_SHUTDOWN}, {@link #CODE_REBOOT}, or {@link #CODE_RESET}
 */
public record XvpClientEvent(int version, int code) implements InputEvent {

  public static final int VERSION_1 = 1;
  public static final int CODE_SHUTDOWN = 2;
  public static final int CODE_REBOOT = 3;
  public static final int CODE_RESET = 4;

  public static XvpClientEvent shutdown() {
    return new XvpClientEvent(VERSION_1, CODE_SHUTDOWN);
  }

  public static XvpClientEvent reboot() {
    return new XvpClientEvent(VERSION_1, CODE_REBOOT);
  }

  public static XvpClientEvent reset() {
    return new XvpClientEvent(VERSION_1, CODE_RESET);
  }
}
