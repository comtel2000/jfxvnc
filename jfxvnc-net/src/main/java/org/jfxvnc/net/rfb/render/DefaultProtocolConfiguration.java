package org.jfxvnc.net.rfb.render;

import java.util.Objects;
import java.util.function.Supplier;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.security.SecurityType;

public class DefaultProtocolConfiguration implements ProtocolConfiguration {

  private volatile ProtocolVersion version = ProtocolVersion.RFB_3_8;
  private volatile PixelFormat clientPixelFormat = PixelFormat.RGB_888;
  private volatile SecurityType security = SecurityType.VNC_Auth;

  private volatile String host = "127.0.0.1";
  private volatile int port = DEFAULT_PORT;
  private volatile int listeningPort = DEFAULT_LISTENING_PORT;
  private volatile String username;
  private volatile String password;
  private volatile Supplier<String> usernameSupplier;
  private volatile Supplier<String> passwordSupplier;
  private volatile Supplier<char[]> passwordProvider;
  private volatile boolean shared = true;
  private volatile boolean ssl = false;
  private volatile boolean verifyTlsCertificate = false;
  private volatile javax.net.ssl.TrustManagerFactory trustManagerFactory;

  private volatile boolean rawEnc = true;
  private volatile boolean copyRectEnc = true;
  private volatile boolean rreEnc = true;
  private volatile boolean hextileEnc = true;
  private volatile boolean zrleEnc = true;
  private volatile boolean tightEnc = true;
  private volatile int tightJpegQuality = 6;
  private volatile int tightCompressionLevel = 6;
  private volatile int fineGrainedJpegQuality = -1;
  private volatile int tightSubsampling = 0;
  private volatile boolean lastRect = true;
  private volatile boolean continuousUpdates = true;
  private volatile boolean zlibEnc = false;
  private volatile boolean clientCursor = false;
  private volatile boolean desktopSize = true;
  private volatile boolean extendedDesktopSize = true;
  private volatile boolean extendedClipboard = true;
  private volatile boolean qemuLedState = true;
  private volatile boolean qemuPointerMotionChange = true;
  private volatile boolean pointerPos = true;
  private volatile boolean xvp = true;
  private volatile int targetFps = 0;

  @Override
  public String getHost() {
    return host;
  }

  @Override
  public void setHost(String host) {
    this.host = host;
  }

  @Override
  public int getPort() {
    return port;
  }

  @Override
  public void setPort(int port) {
    this.port = port;
  }

  @Override
  public int getListeningPort() {
    return listeningPort;
  }

  @Override
  public void setListeningPort(int listeningPort) {
    this.listeningPort = listeningPort;
  }

  @Override
  public String getPassword() {
    return password;
  }

  @Override
  public void setPassword(String password) {
    this.password = password;
  }

  @Override
  public String getUsername() {
    return username;
  }

  @Override
  public void setUsername(String username) {
    this.username = username;
  }

  @Override
  public Supplier<String> getPasswordSupplier() {
    return passwordSupplier;
  }

  @Override
  public void setPasswordSupplier(Supplier<String> passwordSupplier) {
    this.passwordSupplier = passwordSupplier;
  }

  @Override
  public Supplier<char[]> getPasswordProvider() {
    return passwordProvider;
  }

  @Override
  public void setPasswordProvider(Supplier<char[]> passwordProvider) {
    this.passwordProvider = passwordProvider;
  }

  @Override
  public Supplier<String> getUsernameSupplier() {
    return usernameSupplier;
  }

  @Override
  public void setUsernameSupplier(Supplier<String> usernameSupplier) {
    this.usernameSupplier = usernameSupplier;
  }

  @Override
  public boolean isSsl() {
    return ssl;
  }

  @Override
  public void setSsl(boolean ssl) {
    this.ssl = ssl;
  }

  @Override
  public boolean isVerifyTlsCertificate() {
    return verifyTlsCertificate;
  }

  @Override
  public void setVerifyTlsCertificate(boolean verifyTlsCertificate) {
    this.verifyTlsCertificate = verifyTlsCertificate;
  }

  @Override
  public javax.net.ssl.TrustManagerFactory getTrustManagerFactory() {
    return trustManagerFactory;
  }

  @Override
  public void setTrustManagerFactory(javax.net.ssl.TrustManagerFactory trustManagerFactory) {
    this.trustManagerFactory = trustManagerFactory;
  }

  @Override
  public SecurityType getSecurity() {
    return security;
  }

  @Override
  public void setSecurity(SecurityType security) {
    this.security = Objects.requireNonNullElse(security, SecurityType.UNKNOWN);
  }

  @Override
  public boolean isShared() {
    return shared;
  }

  @Override
  public void setShared(boolean shared) {
    this.shared = shared;
  }

  @Override
  public ProtocolVersion getVersion() {
    return version;
  }

  @Override
  public void setVersion(ProtocolVersion version) {
    this.version = Objects.requireNonNull(version, "version must not be null");
  }

  @Override
  public PixelFormat getClientPixelFormat() {
    return clientPixelFormat;
  }

  @Override
  public void setClientPixelFormat(PixelFormat pixelFormat) {
    this.clientPixelFormat = Objects.requireNonNull(pixelFormat, "pixelFormat must not be null");
  }

  @Override
  public boolean isRawEnc() {
    return rawEnc;
  }

  @Override
  public void setRawEnc(boolean rawEnc) {
    this.rawEnc = rawEnc;
  }

  @Override
  public boolean isCopyRectEnc() {
    return copyRectEnc;
  }

  @Override
  public void setCopyRectEnc(boolean copyRectEnc) {
    this.copyRectEnc = copyRectEnc;
  }

  @Override
  public boolean isRreEnc() {
    return rreEnc;
  }

  @Override
  public void setRreEnc(boolean rreEnc) {
    this.rreEnc = rreEnc;
  }

  @Override
  public boolean isHextileEnc() {
    return hextileEnc;
  }

  @Override
  public void setHextileEnc(boolean hextileEnc) {
    this.hextileEnc = hextileEnc;
  }

  @Override
  public boolean isZrleEnc() {
    return zrleEnc;
  }

  @Override
  public void setZrleEnc(boolean zrleEnc) {
    this.zrleEnc = zrleEnc;
  }

  @Override
  public boolean isClientCursor() {
    return clientCursor;
  }

  @Override
  public void setClientCursor(boolean clientCursor) {
    this.clientCursor = clientCursor;
  }

  @Override
  public boolean isDesktopSize() {
    return desktopSize;
  }

  @Override
  public void setDesktopSize(boolean desktopSize) {
    this.desktopSize = desktopSize;
  }

  @Override
  public boolean isExtendedDesktopSize() {
    return extendedDesktopSize;
  }

  @Override
  public void setExtendedDesktopSize(boolean extendedDesktopSize) {
    this.extendedDesktopSize = extendedDesktopSize;
  }

  @Override
  public boolean isExtendedClipboard() {
    return extendedClipboard;
  }

  @Override
  public void setExtendedClipboard(boolean extendedClipboard) {
    this.extendedClipboard = extendedClipboard;
  }

  @Override
  public boolean isTightEnc() {
    return tightEnc;
  }

  @Override
  public void setTightEnc(boolean tightEnc) {
    this.tightEnc = tightEnc;
  }

  @Override
  public int getTightJpegQuality() {
    return tightJpegQuality;
  }

  @Override
  public void setTightJpegQuality(int tightJpegQuality) {
    this.tightJpegQuality = tightJpegQuality < 0 ? -1 : Math.clamp(tightJpegQuality, 0, 9);
  }

  @Override
  public int getTightCompressionLevel() {
    return tightCompressionLevel;
  }

  @Override
  public void setTightCompressionLevel(int tightCompressionLevel) {
    this.tightCompressionLevel =
        tightCompressionLevel < 0 ? -1 : Math.clamp(tightCompressionLevel, 0, 9);
  }

  @Override
  public int getFineGrainedJpegQuality() {
    return fineGrainedJpegQuality;
  }

  @Override
  public void setFineGrainedJpegQuality(int quality) {
    this.fineGrainedJpegQuality = quality < 0 ? -1 : Math.clamp(quality, 0, 100);
  }

  @Override
  public int getTightSubsampling() {
    return tightSubsampling;
  }

  @Override
  public void setTightSubsampling(int subsamplingCode) {
    this.tightSubsampling = subsamplingCode;
  }

  @Override
  public boolean isQemuLedState() {
    return qemuLedState;
  }

  @Override
  public void setQemuLedState(boolean qemuLedState) {
    this.qemuLedState = qemuLedState;
  }

  @Override
  public boolean isQemuPointerMotionChange() {
    return qemuPointerMotionChange;
  }

  @Override
  public void setQemuPointerMotionChange(boolean qemuPointerMotionChange) {
    this.qemuPointerMotionChange = qemuPointerMotionChange;
  }

  @Override
  public boolean isPointerPos() {
    return pointerPos;
  }

  @Override
  public void setPointerPos(boolean pointerPos) {
    this.pointerPos = pointerPos;
  }

  @Override
  public boolean isXvp() {
    return xvp;
  }

  @Override
  public void setXvp(boolean xvp) {
    this.xvp = xvp;
  }

  @Override
  public boolean isLastRect() {
    return lastRect;
  }

  @Override
  public void setLastRect(boolean lastRect) {
    this.lastRect = lastRect;
  }

  @Override
  public boolean isContinuousUpdates() {
    return continuousUpdates;
  }

  @Override
  public void setContinuousUpdates(boolean continuousUpdates) {
    this.continuousUpdates = continuousUpdates;
  }

  @Override
  public boolean isZlibEnc() {
    return zlibEnc;
  }

  @Override
  public void setZlibEnc(boolean zlibEnc) {
    this.zlibEnc = zlibEnc;
  }

  @Override
  public int getTargetFps() {
    return targetFps;
  }

  @Override
  public void setTargetFps(int targetFps) {
    this.targetFps = Math.max(0, targetFps);
  }
}
