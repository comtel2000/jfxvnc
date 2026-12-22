package org.jfxvnc.net.rfb.codec.decoder;

import java.util.List;

/**
 * Event emitted when the server sends an {@code ExtendedDesktopSize} ({@code -308}) update,
 * carrying the reason/status codes and full multi-monitor screen layout.
 */
public record ExtendedDesktopSizeEvent(
    int reason, int status, int width, int height, List<ScreenInfo> screens)
    implements ServerDecoderEvent {

  public static final int REASON_SERVER_INIT_OR_CHANGE = 0;
  public static final int REASON_CLIENT_REQUEST = 1;
  public static final int REASON_OTHER_CLIENT_REQUEST = 2;

  public static final int STATUS_NO_ERROR = 0;
  public static final int STATUS_PROHIBITED = 1;
  public static final int STATUS_OUT_OF_RANGE = 2;
  public static final int STATUS_RESOURCE_UNAVAILABLE = 3;
  public static final int STATUS_INVALID = 4;

  public ExtendedDesktopSizeEvent {
    screens = List.copyOf(screens);
  }

  public boolean isSuccess() {
    return status == STATUS_NO_ERROR;
  }

  public record ScreenInfo(int id, int x, int y, int width, int height, int flags) {}
}
