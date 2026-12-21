package org.jfxvnc.net.rfb.exception;

/** Raised for TCP, DNS, timeout, SSL/TLS, bind, or unexpected disconnect failures. */
public class ConnectionException extends VncException {

  private static final long serialVersionUID = 1L;

  public ConnectionException(VncErrorCode errorCode, Object... args) {
    super(errorCode, args);
  }

  public ConnectionException(VncErrorCode errorCode, Throwable cause, Object... args) {
    super(errorCode, cause, args);
  }

  public ConnectionException(String message) {
    super(VncErrorCode.CONNECTION_FAILED, message, null);
  }

  public ConnectionException(String message, Throwable cause) {
    super(VncErrorCode.CONNECTION_FAILED, message, cause);
  }
}
