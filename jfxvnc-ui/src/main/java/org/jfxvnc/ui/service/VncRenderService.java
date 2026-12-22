package org.jfxvnc.ui.service;

import java.util.function.BiConsumer;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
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
import org.jfxvnc.net.rfb.render.RenderCallback;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VncRenderService implements RenderProtocol {

  private static final Logger logger = LoggerFactory.getLogger(VncRenderService.class);

  private static final double MIN_ZOOM_LEVEL = 0.2;
  private static final double MAX_ZOOM_LEVEL = 5.0;

  private final VncConnection con;
  private final FxProtocolConfiguration fxConfig;

  private BiConsumer<ServerDecoderEvent, ImageRect> eventConsumer;

  private final BooleanProperty listeningMode = new SimpleBooleanProperty(false);

  private final ReadOnlyBooleanWrapper connected = new ReadOnlyBooleanWrapper(false);
  private final ReadOnlyBooleanWrapper connecting = new ReadOnlyBooleanWrapper(false);
  private final ReadOnlyBooleanWrapper online = new ReadOnlyBooleanWrapper(false);
  private final ReadOnlyBooleanWrapper bell = new ReadOnlyBooleanWrapper(false);
  private final ReadOnlyStringWrapper serverCutText = new ReadOnlyStringWrapper();

  private final ReadOnlyObjectWrapper<ConnectInfoEvent> connectInfo = new ReadOnlyObjectWrapper<>();
  private final ReadOnlyObjectWrapper<ProtocolState> protocolState =
      new ReadOnlyObjectWrapper<>(ProtocolState.CLOSED);
  private final ReadOnlyObjectWrapper<InputEventListener> inputEventListener =
      new ReadOnlyObjectWrapper<>();
  private final ReadOnlyObjectWrapper<ColourMapEvent> colourMapEvent =
      new ReadOnlyObjectWrapper<>();
  private final ReadOnlyObjectWrapper<Throwable> exceptionCaught = new ReadOnlyObjectWrapper<>();

  private ReadOnlyObjectWrapper<ImageRect> image;

  private final DoubleProperty zoomLevel = new SimpleDoubleProperty(1.0);
  private final BooleanProperty fullScreen = new SimpleBooleanProperty(false);
  private final BooleanProperty restart = new SimpleBooleanProperty(false);

  public VncRenderService() {
    this(createDefaultConnection());
  }

  private static VncConnection createDefaultConnection() {
    FxProtocolConfiguration config = new FxProtocolConfiguration();
    return new VncConnection(
        r -> {
          Thread t = new Thread(r);
          t.setName("vnc-connection-" + t.threadId());
          t.setDaemon(true);
          return t;
        },
        config);
  }

  public VncRenderService(VncConnection con) {
    this.con = con;
    if (con != null && con.getConfiguration() instanceof FxProtocolConfiguration cfg) {
      this.fxConfig = cfg;
    } else {
      this.fxConfig = new FxProtocolConfiguration();
    }

    if (con != null) {
      con.addConnectedListener(connected::set);
      con.addConnectingListener(connecting::set);
      con.addFaultListener(exceptionCaught::set);
    }

    zoomLevel.addListener((l, a, b) -> {
      if (b.doubleValue() > MAX_ZOOM_LEVEL) {
        zoomLevel.set(MAX_ZOOM_LEVEL);
      } else if (b.doubleValue() < MIN_ZOOM_LEVEL) {
        zoomLevel.set(MIN_ZOOM_LEVEL);
      }
    });
  }

  public void setEventConsumer(BiConsumer<ServerDecoderEvent, ImageRect> c) {
    this.eventConsumer = c;
  }

  public FxProtocolConfiguration getConfiguration() {
    return fxConfig;
  }

  public void connect() {
    con.setRenderProtocol(this);

    if (listeningMode.get()) {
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
    online.set(false);
  }

  @Override
  public void render(ImageRect rect) {
    if (eventConsumer != null) {
      eventConsumer.accept(null, rect);
    }
    if (image != null) {
      image.set(rect);
    }
  }

  @Override
  public void renderComplete(RenderCallback callback) {
    Platform.runLater(callback::renderComplete);
  }

  @Override
  public void eventReceived(ServerDecoderEvent event) {
    logger.debug("event received: {}", event);

    if (eventConsumer != null) {
      eventConsumer.accept(event, null);
    }

    switch (event) {
      case ConnectInfoEvent info -> {
        connectInfo.set(info);
        online.set(true);
      }
      case BellEvent ignored -> bell.set(!bell.get());
      case ServerCutTextEvent(String text) -> serverCutText.set(text);
      case ColourMapEvent colourMap -> colourMapEvent.set(colourMap);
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
    exceptionCaught.set(t);
  }

  @Override
  public void stateChanged(ProtocolState state) {
    protocolState.set(state);
    if (state == ProtocolState.CLOSED) {
      disconnect();
    }
  }

  @Override
  public void registerInputEventListener(InputEventListener listener) {
    inputEventListener.set(listener);
  }

  public ReadOnlyObjectProperty<ConnectInfoEvent> connectInfoProperty() {
    return connectInfo.getReadOnlyProperty();
  }

  public ReadOnlyObjectProperty<ProtocolState> protocolStateProperty() {
    return protocolState.getReadOnlyProperty();
  }

  public ReadOnlyObjectProperty<InputEventListener> inputEventListenerProperty() {
    return inputEventListener.getReadOnlyProperty();
  }

  public ReadOnlyObjectProperty<ImageRect> imageProperty() {
    if (image == null) {
      image = new ReadOnlyObjectWrapper<>();
    }
    return image.getReadOnlyProperty();
  }

  public ReadOnlyObjectProperty<ColourMapEvent> colourMapEventProperty() {
    return colourMapEvent.getReadOnlyProperty();
  }

  public ReadOnlyObjectProperty<Throwable> exceptionCaughtProperty() {
    return exceptionCaught.getReadOnlyProperty();
  }

  public ReadOnlyBooleanProperty connectingProperty() {
    return connecting.getReadOnlyProperty();
  }

  public ReadOnlyBooleanProperty connectedProperty() {
    return connected.getReadOnlyProperty();
  }

  public ReadOnlyBooleanProperty onlineProperty() {
    return online.getReadOnlyProperty();
  }

  public ReadOnlyBooleanProperty bellProperty() {
    return bell.getReadOnlyProperty();
  }

  public ReadOnlyStringProperty serverCutTextProperty() {
    return serverCutText.getReadOnlyProperty();
  }

  public DoubleProperty zoomLevelProperty() {
    return zoomLevel;
  }

  public BooleanProperty fullScreenProperty() {
    return fullScreen;
  }

  public BooleanProperty restartProperty() {
    return restart;
  }

  public BooleanProperty listeningModeProperty() {
    return listeningMode;
  }

  public IntegerProperty listeningPortProperty() {
    return fxConfig.listeningPortProperty();
  }
}
