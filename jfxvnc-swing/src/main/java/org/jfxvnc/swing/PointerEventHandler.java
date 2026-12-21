package org.jfxvnc.swing;

import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import javax.swing.JComponent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonMap;
import org.jfxvnc.net.rfb.codec.encoder.PointerEvent;

public class PointerEventHandler implements KeyButtonMap {

  private volatile double zoomLevel = 1.0;
  private volatile InputEventListener listener;

  private volatile boolean enabled = true;
  private final MouseMotionListener mouseMotionEventHandler;
  private final MouseListener mouseEventHandler;
  private final MouseWheelListener mouseWheelEventHandler;

  public PointerEventHandler() {

    mouseMotionEventHandler =
        new MouseMotionListener() {

          @Override
          public void mouseMoved(MouseEvent e) {
            if (enabled) {
              sendMouseEvents(e);
              e.consume();
            }
          }

          @Override
          public void mouseDragged(MouseEvent e) {
            if (enabled) {
              sendMouseEvents(e);
              e.consume();
            }
          }
        };

    mouseEventHandler =
        new MouseListener() {

          @Override
          public void mouseReleased(MouseEvent e) {
            if (enabled) {
              sendMouseEvents(e);
              e.consume();
            }
          }

          @Override
          public void mousePressed(MouseEvent e) {
            if (enabled) {
              sendMouseEvents(e);
              e.consume();
            }
          }

          @Override
          public void mouseExited(MouseEvent e) {
            if (enabled) {
              sendMouseEvents(e);
              e.consume();
            }
          }

          @Override
          public void mouseEntered(MouseEvent e) {
            if (enabled) {
              sendMouseEvents(e);
              e.consume();
            }
          }

          @Override
          public void mouseClicked(MouseEvent e) {
            if (enabled) {
              sendMouseEvents(e);
              e.consume();
            }
          }
        };

    mouseWheelEventHandler =
        e -> {
          if (enabled) {
            sendScrollEvents(e);
            e.consume();
          }
        };
  }

  public void setInputEventListener(InputEventListener listener) {
    this.listener = listener;
  }

  public void setEnabled(boolean ena) {
    this.enabled = ena;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public double getZoomLevel() {
    return zoomLevel;
  }

  public void setZoomLevel(double zoomLevel) {
    this.zoomLevel = zoomLevel > 0 ? zoomLevel : 1.0;
  }

  public void register(JComponent node) {
    node.addMouseMotionListener(mouseMotionEventHandler);
    node.addMouseListener(mouseEventHandler);
    node.addMouseWheelListener(mouseWheelEventHandler);
  }

  public void unregister(JComponent node) {
    node.removeMouseMotionListener(mouseMotionEventHandler);
    node.removeMouseListener(mouseEventHandler);
    node.removeMouseWheelListener(mouseWheelEventHandler);
  }

  private void sendMouseEvents(MouseEvent event) {
    double zoom = zoomLevel;
    int xPos = (int) Math.floor(event.getX() / zoom);
    int yPos = (int) Math.floor(event.getY() / zoom);

    byte buttonMask = 0;
    if (event.getID() == MouseEvent.MOUSE_PRESSED || event.getID() == MouseEvent.MOUSE_DRAGGED) {
      if (event.getButton() == MouseEvent.BUTTON2) {
        buttonMask = 2;
      } else if (event.getButton() == MouseEvent.BUTTON3) {
        buttonMask = 4;
      } else {
        buttonMask = 1;
      }
      fire(new PointerEvent(buttonMask, xPos, yPos));
    } else if (event.getID() == MouseEvent.MOUSE_RELEASED
        || event.getID() == MouseEvent.MOUSE_MOVED) {
      buttonMask = 0;
    }

    fire(new PointerEvent(buttonMask, xPos, yPos));
  }

  private void sendScrollEvents(MouseWheelEvent event) {
    double zoom = zoomLevel;
    fire(
        new PointerEvent(
            event.getWheelRotation() > 0 ? (byte) 8 : (byte) 16,
            (int) Math.floor(event.getX() / zoom),
            (int) Math.floor(event.getY() / zoom)));
  }

  private synchronized void fire(PointerEvent msg) {
    InputEventListener l = listener;
    if (l != null) {
      l.sendInputEvent(msg);
    }
  }
}
