package org.jfxvnc.net.rfb.codec.decoder;

/**
 * Event emitted when the server sends an {@code xvp} ({@code 250}) server message.
 *
 * @param version xvp protocol version (typically {@code 1})
 * @param code {@link #CODE_FAIL}, {@link #CODE_INIT}
 */
public record XvpEvent(int version, int code) implements ServerDecoderEvent {

  public static final int CODE_FAIL = 0;
  public static final int CODE_INIT = 1;

  public boolean isInit() {
    return code == CODE_INIT;
  }
}
