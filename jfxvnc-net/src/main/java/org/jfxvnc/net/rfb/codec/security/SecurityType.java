package org.jfxvnc.net.rfb.codec.security;

/** VNC SecurityType types */
public enum SecurityType {
  AUTO(-2),
  UNKNOWN(-1),
  INVALID(0),
  NONE(1),
  VNC_Auth(2),
  RA2(5),
  RA2ne(6),
  Tight(16),
  Ultra(17),
  TLS(18),
  VeNCrypt(19),
  GTK_VNC_SAS(20),
  MD5(21),
  Colin_Dean_xvp(22),
  APPLE_DH(30);

  private final int type;

  private SecurityType(int type) {
    this.type = type;
  }

  public static SecurityType valueOf(int type) {
    for (SecurityType e : values()) {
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
