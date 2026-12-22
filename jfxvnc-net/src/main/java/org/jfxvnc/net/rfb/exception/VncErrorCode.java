package org.jfxvnc.net.rfb.exception;

/** Typed error codes for VNC connection, authentication, and RFB protocol failures. */
public enum VncErrorCode {
  // Connection & transport errors
  CONNECTION_FAILED("vnc.error.connection.failed"),
  CONNECTION_REFUSED("vnc.error.connection.refused"),
  CONNECTION_TIMEOUT("vnc.error.connection.timeout"),
  HOST_UNKNOWN("vnc.error.connection.host_unknown"),
  CONNECTION_CLOSED("vnc.error.connection.closed"),
  LISTENING_FAILED("vnc.error.connection.listening_failed"),
  SSL_HANDSHAKE_FAILED("vnc.error.connection.ssl_failed"),

  // Authentication & security errors
  AUTH_FAILED("vnc.error.auth.failed"),
  AUTH_FAILED_REASON("vnc.error.auth.failed_reason"),
  AUTH_NO_SECURITY_TYPES("vnc.error.auth.no_security_types"),
  AUTH_TYPE_NOT_SUPPORTED("vnc.error.auth.type_not_supported"),
  AUTH_TYPE_NOT_IMPLEMENTED("vnc.error.auth.type_not_implemented"),
  AUTH_TIGHT_SRP6A_NOT_SUPPORTED("vnc.error.auth.tight_srp6a_not_supported"),
  AUTH_PASSWORD_REQUIRED("vnc.error.auth.password_required"),
  AUTH_INVALID_CHALLENGE("vnc.error.auth.invalid_challenge"),
  AUTH_ENCRYPTION_FAILED("vnc.error.auth.encryption_failed"),

  // RFB protocol & codec errors
  PROTOCOL_ERROR("vnc.error.protocol.error"),
  PROTOCOL_UNSUPPORTED_VERSION("vnc.error.protocol.unsupported_version"),
  PROTOCOL_UNSUPPORTED_PIXEL_FORMAT("vnc.error.protocol.unsupported_pixel_format"),
  PROTOCOL_UNSUPPORTED_ENCODING("vnc.error.protocol.unsupported_encoding"),
  PROTOCOL_UNKNOWN_MESSAGE("vnc.error.protocol.unknown_message"),
  PROTOCOL_DECODE_ERROR("vnc.error.protocol.decode_error");

  private final String messageKey;

  VncErrorCode(String messageKey) {
    this.messageKey = messageKey;
  }

  public String messageKey() {
    return messageKey;
  }
}
