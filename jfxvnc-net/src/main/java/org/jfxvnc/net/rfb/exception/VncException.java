package org.jfxvnc.net.rfb.exception;

import io.netty.channel.ConnectTimeoutException;
import io.netty.handler.codec.CodecException;
import java.io.EOFException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.channels.ClosedChannelException;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletionException;
import javax.net.ssl.SSLException;

/**
 * Base exception for all VNC connection, authentication, and RFB protocol errors, carrying a
 * structured {@link VncErrorCode} and supporting localized messages via {@link VncMessages}.
 */
public class VncException extends Exception {

  private static final long serialVersionUID = 1L;

  private final VncErrorCode errorCode;
  private final Object[] args;
  private final boolean customMessage;

  public VncException(VncErrorCode errorCode, Object... args) {
    this(errorCode, null, args);
  }

  public VncException(VncErrorCode errorCode, Throwable cause, Object... args) {
    super(
        VncMessages.get(Locale.ROOT, Objects.requireNonNull(errorCode, "errorCode"), args), cause);
    this.errorCode = errorCode;
    this.args = args != null ? args.clone() : new Object[0];
    this.customMessage = false;
  }

  protected VncException(VncErrorCode errorCode, String message, Throwable cause) {
    super(message, cause);
    this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    this.args = message != null ? new Object[] {message} : new Object[0];
    this.customMessage = true;
  }

  public VncErrorCode getErrorCode() {
    return errorCode;
  }

  public Object[] getArgs() {
    return args.clone();
  }

  @Override
  public String getLocalizedMessage() {
    return getLocalizedMessage(Locale.getDefault());
  }

  public String getLocalizedMessage(Locale locale) {
    if (customMessage) {
      return getMessage();
    }
    return VncMessages.get(locale, errorCode, args);
  }

  /** Wraps or unwraps a raw {@link Throwable} into a typed {@link VncException}. */
  public static VncException from(Throwable cause) {
    return from(cause, null, -1);
  }

  /**
   * Wraps or unwraps a raw {@link Throwable} into a typed {@link VncException} with optional target
   * endpoint context.
   */
  public static VncException from(Throwable cause, String host, int port) {
    Throwable unwrapped = unwrap(cause);
    if (unwrapped instanceof VncException vnc) {
      return vnc;
    }
    String endpoint = formatEndpoint(host, port);
    if (unwrapped instanceof ConnectTimeoutException
        || unwrapped instanceof SocketTimeoutException) {
      return new ConnectionException(VncErrorCode.CONNECTION_TIMEOUT, unwrapped, endpoint);
    }
    if (unwrapped instanceof UnknownHostException uhe) {
      String target = host != null && !host.isBlank() ? host : safeMessage(uhe);
      return new ConnectionException(VncErrorCode.HOST_UNKNOWN, unwrapped, target);
    }
    if (unwrapped instanceof ConnectException) {
      return new ConnectionException(VncErrorCode.CONNECTION_REFUSED, unwrapped, endpoint);
    }
    if (unwrapped instanceof SSLException) {
      return new ConnectionException(
          VncErrorCode.SSL_HANDSHAKE_FAILED, unwrapped, safeMessage(unwrapped));
    }
    if (unwrapped instanceof ClosedChannelException || unwrapped instanceof EOFException) {
      return new ConnectionException(VncErrorCode.CONNECTION_CLOSED, unwrapped);
    }
    return new ConnectionException(
        VncErrorCode.CONNECTION_FAILED, unwrapped, safeMessage(unwrapped));
  }

  private static Throwable unwrap(Throwable cause) {
    Throwable current = cause;
    while (current != null) {
      if (current instanceof VncException) {
        return current;
      }
      if ((current instanceof CodecException || current instanceof CompletionException)
          && current.getCause() != null) {
        current = current.getCause();
        continue;
      }
      break;
    }
    return current;
  }

  private static String formatEndpoint(String host, int port) {
    if (host == null || host.isBlank()) {
      return port > 0 ? ":" + port : "unknown";
    }
    return port > 0 ? host + ":" + port : host;
  }

  private static String safeMessage(Throwable t) {
    if (t == null) {
      return "unknown";
    }
    return t.getMessage() != null && !t.getMessage().isBlank()
        ? t.getMessage()
        : t.getClass().getSimpleName();
  }
}
