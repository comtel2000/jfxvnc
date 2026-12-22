package org.jfxvnc.net.rfb.codec;

public enum ServerEvent {
  UNKNOWN(Integer.MIN_VALUE),

  FRAMEBUFFER_UPDATE(0),

  SET_COLOR_MAP_ENTRIES(1),

  BELL(2),

  SERVER_CUT_TEXT(3),

  END_OF_CONTINUOUS_UPDATES(150),

  FENCE(248),

  AL(255),

  VMWare_A(254),

  VMWare_B(127),

  GII(253),

  TIGHT(252),

  PO_SET_DESKTOP_SIZE(251),

  CD_XVP(250),

  OLIVE_CALL_CONTROL(249);

  private final int type;

  private ServerEvent(int type) {
    this.type = type;
  }

  public static ServerEvent valueOf(int type) {
    for (ServerEvent e : values()) {
      if (e.type == type) {
        return e;
      }
    }
    return UNKNOWN;
  }

  public int getType() {
    return type;
  }
}
