package org.jfxvnc.net.rfb.codec.security.vencrypt;

/** RFB VeNCrypt 0.2 security sub-types. */
public enum VeNCryptSubType {
  UNKNOWN(-1, false, false, false),
  PLAIN(256, false, false, true),
  TLS_NONE(257, true, false, false),
  TLS_VNC(258, true, true, false),
  TLS_PLAIN(259, true, false, true),
  X509_NONE(260, true, false, false),
  X509_VNC(261, true, true, false),
  X509_PLAIN(262, true, false, true);

  private final int code;
  private final boolean tls;
  private final boolean vncAuth;
  private final boolean plainAuth;

  VeNCryptSubType(int code, boolean tls, boolean vncAuth, boolean plainAuth) {
    this.code = code;
    this.tls = tls;
    this.vncAuth = vncAuth;
    this.plainAuth = plainAuth;
  }

  public int getCode() {
    return code;
  }

  public boolean usesTls() {
    return tls;
  }

  public boolean usesVncAuth() {
    return vncAuth;
  }

  public boolean usesPlainAuth() {
    return plainAuth;
  }

  public static VeNCryptSubType valueOf(int code) {
    for (VeNCryptSubType t : values()) {
      if (t.code == code) {
        return t;
      }
    }
    return UNKNOWN;
  }
}
