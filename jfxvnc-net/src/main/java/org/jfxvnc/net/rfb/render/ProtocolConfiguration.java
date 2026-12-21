package org.jfxvnc.net.rfb.render;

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

  boolean isZlibEnc();

  void setZlibEnc(boolean zlibEnc);

  /**
   * Target maximum frame rate for incremental framebuffer update requests. {@code 0} disables
   * pacing (requests next frame immediately on render completion).
   */
  int getTargetFps();

  void setTargetFps(int targetFps);
}
