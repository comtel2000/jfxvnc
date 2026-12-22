package org.jfxvnc.ui.service;

import java.util.function.Supplier;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

/** OpenJFX property-backed implementation of {@link ProtocolConfiguration}. */
public class FxProtocolConfiguration implements ProtocolConfiguration {

  private final ObjectProperty<ProtocolVersion> version =
      new SimpleObjectProperty<>(ProtocolVersion.RFB_3_8);
  private final ObjectProperty<PixelFormat> clientPixelFormat =
      new SimpleObjectProperty<>(PixelFormat.RGB_888);
  private final ObjectProperty<SecurityType> security =
      new SimpleObjectProperty<>(SecurityType.VNC_Auth);

  private final StringProperty host = new SimpleStringProperty("127.0.0.1");
  private final IntegerProperty port = new SimpleIntegerProperty(DEFAULT_PORT);
  private final IntegerProperty listeningPort = new SimpleIntegerProperty(DEFAULT_LISTENING_PORT);
  private final StringProperty username = new SimpleStringProperty();
  private final StringProperty password = new SimpleStringProperty();
  private volatile Supplier<String> usernameSupplier;
  private volatile Supplier<String> passwordSupplier;
  private volatile Supplier<char[]> passwordProvider;
  private final BooleanProperty shared = new SimpleBooleanProperty(true);
  private final BooleanProperty ssl = new SimpleBooleanProperty(false);

  private final BooleanProperty rawEnc = new SimpleBooleanProperty(true);
  private final BooleanProperty copyRectEnc = new SimpleBooleanProperty(true);
  private final BooleanProperty rreEnc = new SimpleBooleanProperty(true);
  private final BooleanProperty hextileEnc = new SimpleBooleanProperty(true);
  private final BooleanProperty zrleEnc = new SimpleBooleanProperty(true);
  private final BooleanProperty tightEnc = new SimpleBooleanProperty(true);
  private final IntegerProperty tightJpegQuality = new SimpleIntegerProperty(6);
  private final IntegerProperty tightCompressionLevel = new SimpleIntegerProperty(6);
  private final BooleanProperty lastRect = new SimpleBooleanProperty(true);
  private final BooleanProperty continuousUpdates = new SimpleBooleanProperty(true);
  private final BooleanProperty zlibEnc = new SimpleBooleanProperty(false);
  private final BooleanProperty clientCursor = new SimpleBooleanProperty(false);
  private final BooleanProperty desktopSize = new SimpleBooleanProperty(true);
  private final BooleanProperty extendedDesktopSize = new SimpleBooleanProperty(true);
  private final BooleanProperty extendedClipboard = new SimpleBooleanProperty(true);
  private final IntegerProperty targetFps = new SimpleIntegerProperty(0);

  public StringProperty hostProperty() {
    return host;
  }

  public IntegerProperty portProperty() {
    return port;
  }

  public IntegerProperty listeningPortProperty() {
    return listeningPort;
  }

  public StringProperty usernameProperty() {
    return username;
  }

  public StringProperty passwordProperty() {
    return password;
  }

  public BooleanProperty sslProperty() {
    return ssl;
  }

  public ObjectProperty<SecurityType> securityProperty() {
    return security;
  }

  public BooleanProperty sharedProperty() {
    return shared;
  }

  public ObjectProperty<ProtocolVersion> versionProperty() {
    return version;
  }

  public ObjectProperty<PixelFormat> clientPixelFormatProperty() {
    return clientPixelFormat;
  }

  public BooleanProperty rawEncProperty() {
    return rawEnc;
  }

  public BooleanProperty copyRectEncProperty() {
    return copyRectEnc;
  }

  public BooleanProperty rreEncProperty() {
    return rreEnc;
  }

  public BooleanProperty hextileEncProperty() {
    return hextileEnc;
  }

  public BooleanProperty zrleEncProperty() {
    return zrleEnc;
  }

  public BooleanProperty tightEncProperty() {
    return tightEnc;
  }

  public IntegerProperty tightJpegQualityProperty() {
    return tightJpegQuality;
  }

  public IntegerProperty tightCompressionLevelProperty() {
    return tightCompressionLevel;
  }

  public BooleanProperty lastRectProperty() {
    return lastRect;
  }

  public BooleanProperty continuousUpdatesProperty() {
    return continuousUpdates;
  }

  public IntegerProperty targetFpsProperty() {
    return targetFps;
  }

  public BooleanProperty clientCursorProperty() {
    return clientCursor;
  }

  public BooleanProperty desktopSizeProperty() {
    return desktopSize;
  }

  public BooleanProperty zlibEncProperty() {
    return zlibEnc;
  }

  @Override
  public String getHost() {
    return host.get();
  }

  @Override
  public void setHost(String value) {
    host.set(value);
  }

  @Override
  public int getPort() {
    return port.get();
  }

  @Override
  public void setPort(int value) {
    port.set(value);
  }

  @Override
  public int getListeningPort() {
    return listeningPort.get();
  }

  @Override
  public void setListeningPort(int value) {
    listeningPort.set(value);
  }

  @Override
  public String getPassword() {
    return password.get();
  }

  @Override
  public void setPassword(String value) {
    password.set(value);
  }

  @Override
  public String getUsername() {
    return username.get();
  }

  @Override
  public void setUsername(String value) {
    username.set(value);
  }

  @Override
  public Supplier<String> getPasswordSupplier() {
    return passwordSupplier;
  }

  @Override
  public void setPasswordSupplier(Supplier<String> supplier) {
    this.passwordSupplier = supplier;
  }

  @Override
  public Supplier<char[]> getPasswordProvider() {
    return passwordProvider;
  }

  @Override
  public void setPasswordProvider(Supplier<char[]> provider) {
    this.passwordProvider = provider;
  }

  @Override
  public Supplier<String> getUsernameSupplier() {
    return usernameSupplier;
  }

  @Override
  public void setUsernameSupplier(Supplier<String> supplier) {
    this.usernameSupplier = supplier;
  }

  @Override
  public boolean isSsl() {
    return ssl.get();
  }

  @Override
  public void setSsl(boolean value) {
    ssl.set(value);
  }

  @Override
  public SecurityType getSecurity() {
    return security.get();
  }

  @Override
  public void setSecurity(SecurityType value) {
    security.set(value);
  }

  @Override
  public boolean isShared() {
    return shared.get();
  }

  @Override
  public void setShared(boolean value) {
    shared.set(value);
  }

  @Override
  public ProtocolVersion getVersion() {
    return version.get();
  }

  @Override
  public void setVersion(ProtocolVersion value) {
    version.set(value);
  }

  @Override
  public PixelFormat getClientPixelFormat() {
    return clientPixelFormat.get();
  }

  @Override
  public void setClientPixelFormat(PixelFormat value) {
    clientPixelFormat.set(value);
  }

  @Override
  public boolean isRawEnc() {
    return rawEnc.get();
  }

  @Override
  public void setRawEnc(boolean value) {
    rawEnc.set(value);
  }

  @Override
  public boolean isCopyRectEnc() {
    return copyRectEnc.get();
  }

  @Override
  public void setCopyRectEnc(boolean value) {
    copyRectEnc.set(value);
  }

  @Override
  public boolean isHextileEnc() {
    return hextileEnc.get();
  }

  @Override
  public void setHextileEnc(boolean value) {
    hextileEnc.set(value);
  }

  @Override
  public boolean isClientCursor() {
    return clientCursor.get();
  }

  @Override
  public void setClientCursor(boolean value) {
    clientCursor.set(value);
  }

  @Override
  public boolean isDesktopSize() {
    return desktopSize.get();
  }

  @Override
  public void setDesktopSize(boolean value) {
    desktopSize.set(value);
  }

  @Override
  public boolean isExtendedDesktopSize() {
    return extendedDesktopSize.get();
  }

  @Override
  public void setExtendedDesktopSize(boolean value) {
    extendedDesktopSize.set(value);
  }

  @Override
  public boolean isExtendedClipboard() {
    return extendedClipboard.get();
  }

  @Override
  public void setExtendedClipboard(boolean value) {
    extendedClipboard.set(value);
  }

  @Override
  public boolean isZlibEnc() {
    return zlibEnc.get();
  }

  @Override
  public void setZlibEnc(boolean value) {
    zlibEnc.set(value);
  }

  @Override
  public boolean isRreEnc() {
    return rreEnc.get();
  }

  @Override
  public void setRreEnc(boolean value) {
    rreEnc.set(value);
  }

  @Override
  public boolean isZrleEnc() {
    return zrleEnc.get();
  }

  @Override
  public void setZrleEnc(boolean value) {
    zrleEnc.set(value);
  }

  @Override
  public boolean isTightEnc() {
    return tightEnc.get();
  }

  @Override
  public void setTightEnc(boolean value) {
    tightEnc.set(value);
  }

  @Override
  public int getTightJpegQuality() {
    return tightJpegQuality.get();
  }

  @Override
  public void setTightJpegQuality(int value) {
    tightJpegQuality.set(value < 0 ? -1 : Math.clamp(value, 0, 9));
  }

  @Override
  public int getTightCompressionLevel() {
    return tightCompressionLevel.get();
  }

  @Override
  public void setTightCompressionLevel(int value) {
    tightCompressionLevel.set(value < 0 ? -1 : Math.clamp(value, 0, 9));
  }

  @Override
  public boolean isLastRect() {
    return lastRect.get();
  }

  @Override
  public void setLastRect(boolean value) {
    lastRect.set(value);
  }

  @Override
  public boolean isContinuousUpdates() {
    return continuousUpdates.get();
  }

  @Override
  public void setContinuousUpdates(boolean value) {
    continuousUpdates.set(value);
  }

  @Override
  public int getTargetFps() {
    return targetFps.get();
  }

  @Override
  public void setTargetFps(int value) {
    targetFps.set(Math.max(0, value));
  }
}
