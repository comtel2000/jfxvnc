package org.jfxvnc.swing.service;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.function.BiConsumer;
import javax.swing.SwingUtilities;
import org.jfxvnc.net.rfb.VncConnection;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.decoder.BellEvent;
import org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent;
import org.jfxvnc.net.rfb.codec.decoder.DesktopNameEvent;
import org.jfxvnc.net.rfb.codec.decoder.ExtendedClipboardRequestEvent;
import org.jfxvnc.net.rfb.codec.decoder.ExtendedDesktopSizeEvent;
import org.jfxvnc.net.rfb.codec.decoder.PointerPosEvent;
import org.jfxvnc.net.rfb.codec.decoder.QemuLedStateEvent;
import org.jfxvnc.net.rfb.codec.decoder.QemuPointerMotionChangeEvent;
import org.jfxvnc.net.rfb.codec.decoder.ServerCutTextEvent;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.decoder.XvpEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.render.ConnectInfoEvent;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderCallback;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VncRenderService implements RenderProtocol {

  private static final Logger logger = LoggerFactory.getLogger(VncRenderService.class);

  public static final String PROP_ONLINE = "online";
  public static final String PROP_CONNECTED = "connected";
  public static final String PROP_CONNECTING = "connecting";
  public static final String PROP_BELL = "bell";
  public static final String PROP_SERVER_CUT_TEXT = "serverCutText";
  public static final String PROP_CONNECT_INFO = "connectInfo";
  public static final String PROP_PROTOCOL_STATE = "protocolState";
  public static final String PROP_INPUT_EVENT_LISTENER = "inputEventListener";
  public static final String PROP_COLOUR_MAP_EVENT = "colourMapEvent";
  public static final String PROP_EXCEPTION_CAUGHT = "exceptionCaught";
  public static final String PROP_IMAGE = "image";
  public static final String PROP_ZOOM_LEVEL = "zoomLevel";
  public static final String PROP_FULL_SCREEN = "fullScreen";
  public static final String PROP_RESTART = "restart";
  public static final String PROP_LISTENING_MODE = "listeningMode";

  private static final double MIN_ZOOM_LEVEL = 0.2;
  private static final double MAX_ZOOM_LEVEL = 5.0;

  private final VncConnection con;
  private final PropertyChangeSupport pcs = new PropertyChangeSupport(this);

  private BiConsumer<ServerDecoderEvent, ImageRect> eventConsumer;

  private volatile boolean listeningMode = false;
  private volatile boolean online = false;
  private volatile boolean bell = false;
  private volatile String serverCutText;

  private volatile ConnectInfoEvent connectInfo;
  private volatile ProtocolState protocolState = ProtocolState.CLOSED;
  private volatile InputEventListener inputEventListener;
  private volatile ColourMapEvent colourMapEvent;
  private volatile Throwable exceptionCaught;
  private volatile ImageRect image;

  private volatile double zoomLevel = 1.0;
  private volatile boolean fullScreen = false;
  private volatile boolean restart = false;

  public VncRenderService() {
    this(new VncConnection());
  }

  public VncRenderService(VncConnection con) {
    this.con = con;
    if (con != null) {
      con.addConnectedListener(v -> pcs.firePropertyChange(PROP_CONNECTED, !v, v.booleanValue()));
      con.addConnectingListener(v -> pcs.firePropertyChange(PROP_CONNECTING, !v, v.booleanValue()));
      con.addFaultListener(this::exceptionCaught);
    }
  }

  public void addPropertyChangeListener(PropertyChangeListener listener) {
    pcs.addPropertyChangeListener(listener);
  }

  public void removePropertyChangeListener(PropertyChangeListener listener) {
    pcs.removePropertyChangeListener(listener);
  }

  public void addPropertyChangeListener(String propertyName, PropertyChangeListener listener) {
    pcs.addPropertyChangeListener(propertyName, listener);
  }

  public void removePropertyChangeListener(String propertyName, PropertyChangeListener listener) {
    pcs.removePropertyChangeListener(propertyName, listener);
  }

  public void setEventConsumer(BiConsumer<ServerDecoderEvent, ImageRect> c) {
    this.eventConsumer = c;
  }

  public ProtocolConfiguration getConfiguration() {
    return con.getConfiguration();
  }

  public void connect() {
    con.setRenderProtocol(this);

    if (listeningMode) {
      con.startListeningMode()
          .whenComplete((c, th) -> {
            if (th != null) {
              exceptionCaught(th);
              disconnect();
            }
          });
      return;
    }
    con.connect()
        .whenComplete((c, th) -> {
          if (th != null) {
            exceptionCaught(th);
            disconnect();
          }
        });
  }

  public void disconnect() {
    if (con != null) {
      con.disconnect();
    }
    setOnline(false);
  }

  @Override
  public void render(ImageRect rect) {
    BiConsumer<ServerDecoderEvent, ImageRect> consumer = eventConsumer;
    if (consumer != null) {
      consumer.accept(null, rect);
    }
    if (pcs.hasListeners(PROP_IMAGE)) {
      ImageRect old = this.image;
      this.image = rect;
      pcs.firePropertyChange(PROP_IMAGE, old, rect);
    }
  }

  @Override
  public void renderComplete(RenderCallback callback) {
    SwingUtilities.invokeLater(callback::renderComplete);
  }

  @Override
  public void eventReceived(ServerDecoderEvent event) {
    logger.debug("event received: {}", event);

    BiConsumer<ServerDecoderEvent, ImageRect> consumer = eventConsumer;
    if (consumer != null) {
      consumer.accept(event, null);
    }

    switch (event) {
      case ConnectInfoEvent info -> {
        ConnectInfoEvent old = this.connectInfo;
        this.connectInfo = info;
        pcs.firePropertyChange(PROP_CONNECT_INFO, old, info);
        setOnline(true);
      }
      case BellEvent ignored -> {
        boolean old = this.bell;
        this.bell = !old;
        pcs.firePropertyChange(PROP_BELL, old, this.bell);
      }
      case ServerCutTextEvent(String text) -> {
        String old = this.serverCutText;
        this.serverCutText = text;
        pcs.firePropertyChange(PROP_SERVER_CUT_TEXT, old, text);
      }
      case ColourMapEvent colourMap -> {
        ColourMapEvent old = this.colourMapEvent;
        this.colourMapEvent = colourMap;
        pcs.firePropertyChange(PROP_COLOUR_MAP_EVENT, old, colourMap);
      }
      case DesktopNameEvent(String name) -> logger.debug("desktop name updated: {}", name);
      case PointerPosEvent(int x, int y) -> logger.trace("pointer position: ({}, {})", x, y);
      case ExtendedDesktopSizeEvent ext ->
          logger.debug(
              "extended desktop size: {}x{} reason={} status={} screens={}",
              ext.width(),
              ext.height(),
              ext.reason(),
              ext.status(),
              ext.screens().size());
      case QemuLedStateEvent led ->
          logger.debug(
              "LED state: caps={} num={} scroll={}",
              led.isCapsLock(),
              led.isNumLock(),
              led.isScrollLock());
      case QemuPointerMotionChangeEvent motion ->
          logger.debug("pointer motion mode: {}", motion.relative() ? "relative" : "absolute");
      case ExtendedClipboardRequestEvent req ->
          logger.debug(
              "extended clipboard {}: formats=0x{}",
              req.isPeek() ? "peek" : "request",
              Integer.toHexString(req.formats()));
      case XvpEvent xvp -> logger.debug("xvp event: version={} code={}", xvp.version(), xvp.code());
      default -> logger.warn("not handled event: {}", event);
    }
  }

  @Override
  public void exceptionCaught(Throwable t) {
    Throwable old = this.exceptionCaught;
    this.exceptionCaught = t;
    pcs.firePropertyChange(PROP_EXCEPTION_CAUGHT, old, t);
  }

  @Override
  public void stateChanged(ProtocolState state) {
    ProtocolState old = this.protocolState;
    this.protocolState = state;
    pcs.firePropertyChange(PROP_PROTOCOL_STATE, old, state);
    if (state == ProtocolState.CLOSED) {
      disconnect();
    }
  }

  @Override
  public void registerInputEventListener(InputEventListener listener) {
    InputEventListener old = this.inputEventListener;
    this.inputEventListener = listener;
    pcs.firePropertyChange(PROP_INPUT_EVENT_LISTENER, old, listener);
  }

  private void setOnline(boolean value) {
    boolean old = this.online;
    this.online = value;
    pcs.firePropertyChange(PROP_ONLINE, old, value);
  }

  public ConnectInfoEvent getConnectInfo() {
    return connectInfo;
  }

  public ProtocolState getProtocolState() {
    return protocolState;
  }

  public InputEventListener getInputEventListener() {
    return inputEventListener;
  }

  public ImageRect getImage() {
    return image;
  }

  public ColourMapEvent getColourMapEvent() {
    return colourMapEvent;
  }

  public Throwable getExceptionCaught() {
    return exceptionCaught;
  }

  public boolean isConnecting() {
    return con != null && con.isConnecting();
  }

  public boolean isConnected() {
    return con != null && con.isConnected();
  }

  public boolean isOnline() {
    return online;
  }

  public boolean isBell() {
    return bell;
  }

  public String getServerCutText() {
    return serverCutText;
  }

  public double getZoomLevel() {
    return zoomLevel;
  }

  public void setZoomLevel(double value) {
    double clamped = Math.max(MIN_ZOOM_LEVEL, Math.min(MAX_ZOOM_LEVEL, value));
    double old = this.zoomLevel;
    this.zoomLevel = clamped;
    pcs.firePropertyChange(PROP_ZOOM_LEVEL, old, clamped);
  }

  public boolean isFullScreen() {
    return fullScreen;
  }

  public void setFullScreen(boolean fullScreen) {
    boolean old = this.fullScreen;
    this.fullScreen = fullScreen;
    pcs.firePropertyChange(PROP_FULL_SCREEN, old, fullScreen);
  }

  public boolean isRestart() {
    return restart;
  }

  public void setRestart(boolean restart) {
    boolean old = this.restart;
    this.restart = restart;
    pcs.firePropertyChange(PROP_RESTART, old, restart);
  }

  public boolean isListeningMode() {
    return listeningMode;
  }

  public void setListeningMode(boolean listeningMode) {
    boolean old = this.listeningMode;
    this.listeningMode = listeningMode;
    pcs.firePropertyChange(PROP_LISTENING_MODE, old, listeningMode);
  }

  public int getListeningPort() {
    return getConfiguration().getListeningPort();
  }

  public void setListeningPort(int port) {
    getConfiguration().setListeningPort(port);
  }
}
