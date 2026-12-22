package org.jfxvnc.net.rfb.render;

import java.util.function.Supplier;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.security.SecurityType;

public interface ProtocolConfiguration {

  int DEFAULT_PORT = 5900;
  int DEFAULT_LISTENING_PORT = 5500;

  String getHost();

  void setHost(String host);

  int getPort();

  void setPort(int port);

  int getListeningPort();

  void setListeningPort(int listeningPort);

  String getPassword();

  void setPassword(String password);

  default String getUsername() {
    return null;
  }

  default void setUsername(String username) {}

  default Supplier<String> getPasswordSupplier() {
    return null;
  }

  default void setPasswordSupplier(Supplier<String> supplier) {}

  /**
   * Optional lazy password provider returning a mutable {@code char[]} (preferred over {@link
   * #getPassword()} and {@link #getPasswordSupplier()} so encoders can zero the array after use
   * without storing credentials in immutable {@link String}s).
   */
  default Supplier<char[]> getPasswordProvider() {
    return null;
  }

  default void setPasswordProvider(Supplier<char[]> provider) {}

  default Supplier<String> getUsernameSupplier() {
    return null;
  }

  default void setUsernameSupplier(Supplier<String> supplier) {}

  /**
   * Resolves the password as a mutable {@code char[]} (callers should zero the returned array after
   * use). Checks {@link #getPasswordProvider()}, then {@link #getPassword()}, then {@link
   * #getPasswordSupplier()}.
   */
  default char[] resolvePasswordChars() {
    Supplier<char[]> provider = getPasswordProvider();
    if (provider != null) {
      char[] provided = provider.get();
      if (provided != null && provided.length > 0) {
        return provided;
      }
    }
    String pwd = getPassword();
    if (pwd != null && !pwd.isEmpty()) {
      return pwd.toCharArray();
    }
    Supplier<String> supplier = getPasswordSupplier();
    if (supplier != null) {
      String supplied = supplier.get();
      if (supplied != null) {
        return supplied.toCharArray();
      }
    }
    return new char[0];
  }

  /**
   * Resolves the password from {@link #getPasswordProvider()}, {@link #getPassword()}, or {@link
   * #getPasswordSupplier()}.
   */
  default String resolvePassword() {
    char[] chars = resolvePasswordChars();
    try {
      return new String(chars);
    } finally {
      java.util.Arrays.fill(chars, '\0');
    }
  }

  /**
   * Resolves the username from {@link #getUsername()}, falling back to {@link
   * #getUsernameSupplier()} if configured.
   */
  default String resolveUsername() {
    String user = getUsername();
    if (user != null && !user.isEmpty()) {
      return user;
    }
    Supplier<String> supplier = getUsernameSupplier();
    if (supplier != null) {
      String supplied = supplier.get();
      if (supplied != null) {
        return supplied;
      }
    }
    return user != null ? user : "";
  }

  boolean isSsl();

  void setSsl(boolean ssl);

  SecurityType getSecurity();

  void setSecurity(SecurityType security);

  boolean isShared();

  void setShared(boolean shared);

  ProtocolVersion getVersion();

  void setVersion(ProtocolVersion version);

  PixelFormat getClientPixelFormat();

  void setClientPixelFormat(PixelFormat pixelFormat);

  boolean isRawEnc();

  void setRawEnc(boolean rawEnc);

  boolean isCopyRectEnc();

  void setCopyRectEnc(boolean copyRectEnc);

  boolean isRreEnc();

  void setRreEnc(boolean rreEnc);

  boolean isHextileEnc();

  void setHextileEnc(boolean hextileEnc);

  boolean isZrleEnc();

  void setZrleEnc(boolean zrleEnc);

  boolean isClientCursor();

  void setClientCursor(boolean clientCursor);

  boolean isDesktopSize();

  void setDesktopSize(boolean desktopSize);

  default boolean isExtendedDesktopSize() {
    return isDesktopSize();
  }

  default void setExtendedDesktopSize(boolean extendedDesktopSize) {}

  default boolean isExtendedClipboard() {
    return true;
  }

  default void setExtendedClipboard(boolean extendedClipboard) {}

  default boolean isDesktopName() {
    return true;
  }

  default void setDesktopName(boolean desktopName) {}

  default boolean isQemuExtendedKeyEvent() {
    return true;
  }

  default void setQemuExtendedKeyEvent(boolean qemuExtendedKeyEvent) {}

  default boolean isTightEnc() {
    return true;
  }

  default void setTightEnc(boolean tightEnc) {}

  /** Tight JPEG quality level ({@code 0..9}), or {@code -1} to disable JPEG sub-encoding. */
  default int getTightJpegQuality() {
    return 6;
  }

  default void setTightJpegQuality(int quality) {}

  /** Tight compression level ({@code 0..9}), or {@code -1} to omit. */
  default int getTightCompressionLevel() {
    return 6;
  }

  default void setTightCompressionLevel(int level) {}

  default boolean isLastRect() {
    return true;
  }

  default void setLastRect(boolean lastRect) {}

  default boolean isContinuousUpdates() {
    return true;
  }

  default void setContinuousUpdates(boolean continuousUpdates) {}

  boolean isZlibEnc();

  void setZlibEnc(boolean zlibEnc);

  /**
   * Target maximum frame rate for incremental framebuffer update requests. {@code 0} disables
   * pacing (requests next frame immediately on render completion).
   */
  int getTargetFps();

  void setTargetFps(int targetFps);
}
