package org.jfxvnc.net.rfb.exception;

public class SecurityException extends AuthenticationException {

  private static final long serialVersionUID = -2832675482799477488L;

  public SecurityException(String message) {
    super(VncErrorCode.AUTH_FAILED_REASON, message);
  }

  public SecurityException(String message, Throwable throwable) {
    super(VncErrorCode.AUTH_FAILED_REASON, throwable, message);
  }

  public SecurityException(VncErrorCode errorCode, Object... args) {
    super(errorCode, args);
  }

  public SecurityException(VncErrorCode errorCode, Throwable cause, Object... args) {
    super(errorCode, cause, args);
  }
}
