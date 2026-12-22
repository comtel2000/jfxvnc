package org.jfxvnc.ui;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonMap;
import org.jfxvnc.net.rfb.codec.encoder.PointerEvent;

public class PointerEventHandler implements KeyButtonMap {

  private double zoomLevel = 1.0;
  private InputEventListener listener;

  private final BooleanProperty enabled = new SimpleBooleanProperty(false);
  private final EventHandler<MouseEvent> mouseEventHandler;
  private final EventHandler<ScrollEvent> scrollEventHandler;

  private final ReadOnlyIntegerWrapper xPosProperty = new ReadOnlyIntegerWrapper(0);
  private final ReadOnlyIntegerWrapper yPosProperty = new ReadOnlyIntegerWrapper(0);

  public PointerEventHandler() {
    mouseEventHandler =
        e -> {
          if (enabled.get()) {
            sendMouseEvents(e);
            e.consume();
          }
        };
    scrollEventHandler =
        e -> {
          if (enabled.get()) {
            sendScrollEvents(e);
            e.consume();
          }
        };
  }

  public void setInputEventListener(InputEventListener listener) {
    this.listener = listener;
  }

  public BooleanProperty enabledProperty() {
    return enabled;
  }

  public void registerZoomLevel(DoubleProperty zoom) {
    java.util.Objects.requireNonNull(zoom, "zoom property must not be null");
    zoomLevel = zoom.get();
    zoom.addListener(l -> zoomLevel = zoom.get());
  }

  public void register(Node node) {

    node.addEventFilter(ScrollEvent.SCROLL, scrollEventHandler);

    node.addEventFilter(MouseEvent.MOUSE_PRESSED, mouseEventHandler);
    node.addEventFilter(MouseEvent.MOUSE_MOVED, mouseEventHandler);
    node.addEventFilter(MouseEvent.MOUSE_DRAGGED, mouseEventHandler);
    node.addEventFilter(MouseEvent.MOUSE_RELEASED, mouseEventHandler);
  }

  public void unregister(Node node) {

    node.removeEventFilter(ScrollEvent.SCROLL, scrollEventHandler);

    node.removeEventFilter(MouseEvent.MOUSE_PRESSED, mouseEventHandler);
    node.removeEventFilter(MouseEvent.MOUSE_MOVED, mouseEventHandler);
    node.removeEventFilter(MouseEvent.MOUSE_DRAGGED, mouseEventHandler);
    node.removeEventFilter(MouseEvent.MOUSE_RELEASED, mouseEventHandler);
  }

  private void sendMouseEvents(MouseEvent event) {
    double scale = zoomLevel > 0 ? zoomLevel : 1.0;
    xPosProperty.set((int) Math.floor(event.getX() / scale));
    yPosProperty.set((int) Math.floor(event.getY() / scale));

    byte buttonMask = 0;
    if (event.getEventType() == MouseEvent.MOUSE_PRESSED
        || event.getEventType() == MouseEvent.MOUSE_DRAGGED) {
      if (event.isMiddleButtonDown()) {
        buttonMask = 2;
      } else if (event.isSecondaryButtonDown()) {
        buttonMask = 4;
      } else {
        buttonMask = 1;
      }
      fire(new PointerEvent(buttonMask, xPosProperty.get(), yPosProperty.get()));
    } else if (event.getEventType() == MouseEvent.MOUSE_RELEASED
        || event.getEventType() == MouseEvent.MOUSE_MOVED) {
      buttonMask = 0;
    }

    fire(new PointerEvent(buttonMask, xPosProperty.get(), yPosProperty.get()));
  }

  private void sendScrollEvents(ScrollEvent event) {
    double scale = zoomLevel > 0 ? zoomLevel : 1.0;
    fire(
        new PointerEvent(
            event.getDeltaY() > 0 ? (byte) 8 : (byte) 16,
            (int) Math.floor(event.getX() / scale),
            (int) Math.floor(event.getY() / scale)));
  }

  private synchronized void fire(PointerEvent msg) {
    if (listener != null) {
      listener.sendInputEvent(msg);
    }
  }

  public ReadOnlyIntegerProperty xPosProperty() {
    return xPosProperty.getReadOnlyProperty();
  }

  public ReadOnlyIntegerProperty yPosProperty() {
    return yPosProperty.getReadOnlyProperty();
  }
}
