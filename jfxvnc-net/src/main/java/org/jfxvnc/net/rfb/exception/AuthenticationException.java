package org.jfxvnc.net.rfb.exception;

/** Raised when VNC security negotiation or authentication fails. */
public class AuthenticationException extends VncException {

  private static final long serialVersionUID = 1L;

  public AuthenticationException(VncErrorCode errorCode, Object... args) {
    super(errorCode, args);
  }

  public AuthenticationException(VncErrorCode errorCode, Throwable cause, Object... args) {
    super(errorCode, cause, args);
  }

  public AuthenticationException(String message) {
    super(VncErrorCode.AUTH_FAILED_REASON, message, null);
  }

  public AuthenticationException(String message, Throwable cause) {
    super(VncErrorCode.AUTH_FAILED_REASON, message, cause);
  }
}
