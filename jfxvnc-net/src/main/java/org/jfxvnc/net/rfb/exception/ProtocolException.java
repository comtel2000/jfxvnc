package org.jfxvnc.net.rfb.exception;

public class ProtocolException extends VncException {

  private static final long serialVersionUID = 5616560775184943955L;

  public ProtocolException(String message) {
    super(VncErrorCode.PROTOCOL_ERROR, message, null);
  }

  public ProtocolException(String message, Throwable throwable) {
    super(VncErrorCode.PROTOCOL_ERROR, message, throwable);
  }

  public ProtocolException(VncErrorCode errorCode, Object... args) {
    super(errorCode, args);
  }

  public ProtocolException(VncErrorCode errorCode, Throwable cause, Object... args) {
    super(errorCode, cause, args);
  }
}
