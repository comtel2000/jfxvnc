package org.jfxvnc.swing;

import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import javax.swing.JComponent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonEvent;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonMap;

/**
 * Pure Java Swing keyboard handler mapping AWT {@link KeyEvent}s to RFB X11 KeySyms, including
 * automatic modifier release on focus loss and {@link #sendCtrlAltDelete()}.
 */
public class SwingKeyButtonEventHandler implements KeyButtonMap {

  private volatile InputEventListener listener;
  private volatile boolean enabled = true;

  private final KeyListener keyListener;
  private final FocusListener focusListener;

  public SwingKeyButtonEventHandler() {
    this.keyListener =
        new KeyAdapter() {
          @Override
          public void keyPressed(KeyEvent e) {
            if (enabled && handleKeyEvent(e, true)) {
              e.consume();
            }
          }

          @Override
          public void keyReleased(KeyEvent e) {
            if (enabled && handleKeyEvent(e, false)) {
              e.consume();
            }
          }
        };

    this.focusListener =
        new FocusAdapter() {
          @Override
          public void focusLost(FocusEvent e) {
            releaseModifiers();
          }
        };
  }

  public void setInputEventListener(InputEventListener listener) {
    this.listener = listener;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public void register(JComponent component) {
    component.setFocusTraversalKeysEnabled(false);
    component.addKeyListener(keyListener);
    component.addFocusListener(focusListener);
  }

  public void unregister(JComponent component) {
    component.removeKeyListener(keyListener);
    component.removeFocusListener(focusListener);
  }

  public void sendCtrlAltDelete() {
    fire(new KeyButtonEvent(true, RFB_Control_L));
    fire(new KeyButtonEvent(true, RFB_Alt_L));
    fire(new KeyButtonEvent(true, RFB_Delete));
    fire(new KeyButtonEvent(false, RFB_Delete));
    fire(new KeyButtonEvent(false, RFB_Alt_L));
    fire(new KeyButtonEvent(false, RFB_Control_L));
  }

  public void releaseModifiers() {
    fire(new KeyButtonEvent(false, RFB_Shift_L));
    fire(new KeyButtonEvent(false, RFB_Shift_R));
    fire(new KeyButtonEvent(false, RFB_Control_L));
    fire(new KeyButtonEvent(false, RFB_Control_R));
    fire(new KeyButtonEvent(false, RFB_Alt_L));
    fire(new KeyButtonEvent(false, RFB_Alt_R));
    fire(new KeyButtonEvent(false, RFB_Meta_L));
    fire(new KeyButtonEvent(false, RFB_Meta_R));
  }

  private boolean handleKeyEvent(KeyEvent e, boolean down) {
    int keysym = mapToKeySym(e);
    if (keysym == 0) {
      return false;
    }
    fire(new KeyButtonEvent(down, keysym));
    return true;
  }

  public static int mapToKeySym(KeyEvent e) {
    int code = e.getKeyCode();
    int loc = e.getKeyLocation();
    int special =
        switch (code) {
          case KeyEvent.VK_BACK_SPACE -> RFB_BackSpace;
          case KeyEvent.VK_TAB -> RFB_Tab;
          case KeyEvent.VK_ENTER -> loc == KeyEvent.KEY_LOCATION_NUMPAD ? RFB_KP_Enter : RFB_Return;
          case KeyEvent.VK_ESCAPE -> RFB_Escape;
          case KeyEvent.VK_DELETE -> RFB_Delete;
          case KeyEvent.VK_INSERT -> RFB_Insert;
          case KeyEvent.VK_HOME -> RFB_Home;
          case KeyEvent.VK_END -> RFB_End;
          case KeyEvent.VK_PAGE_UP -> RFB_Page_Up;
          case KeyEvent.VK_PAGE_DOWN -> RFB_Page_Down;
          case KeyEvent.VK_LEFT -> RFB_Left;
          case KeyEvent.VK_UP -> RFB_Up;
          case KeyEvent.VK_RIGHT -> RFB_Right;
          case KeyEvent.VK_DOWN -> RFB_Down;
          case KeyEvent.VK_PAUSE -> RFB_Pause;
          case KeyEvent.VK_PRINTSCREEN -> RFB_Print;
          case KeyEvent.VK_SCROLL_LOCK -> RFB_Scroll_Lock;
          case KeyEvent.VK_NUM_LOCK -> RFB_Num_Lock;
          case KeyEvent.VK_CAPS_LOCK -> RFB_Caps_Lock;
          case KeyEvent.VK_CONTEXT_MENU -> RFB_Menu;
          case KeyEvent.VK_SHIFT -> loc == KeyEvent.KEY_LOCATION_RIGHT ? RFB_Shift_R : RFB_Shift_L;
          case KeyEvent.VK_CONTROL ->
              loc == KeyEvent.KEY_LOCATION_RIGHT ? RFB_Control_R : RFB_Control_L;
          case KeyEvent.VK_ALT -> loc == KeyEvent.KEY_LOCATION_RIGHT ? RFB_Alt_R : RFB_Alt_L;
          case KeyEvent.VK_ALT_GRAPH -> RFB_ISO_Level3_Shift;
          case KeyEvent.VK_META -> loc == KeyEvent.KEY_LOCATION_RIGHT ? RFB_Meta_R : RFB_Meta_L;
          case KeyEvent.VK_WINDOWS ->
              loc == KeyEvent.KEY_LOCATION_RIGHT ? RFB_Super_R : RFB_Super_L;
          case KeyEvent.VK_F1 -> RFB_F1;
          case KeyEvent.VK_F2 -> RFB_F2;
          case KeyEvent.VK_F3 -> RFB_F3;
          case KeyEvent.VK_F4 -> RFB_F4;
          case KeyEvent.VK_F5 -> RFB_F5;
          case KeyEvent.VK_F6 -> RFB_F6;
          case KeyEvent.VK_F7 -> RFB_F7;
          case KeyEvent.VK_F8 -> RFB_F8;
          case KeyEvent.VK_F9 -> RFB_F9;
          case KeyEvent.VK_F10 -> RFB_F10;
          case KeyEvent.VK_F11 -> RFB_F11;
          case KeyEvent.VK_F12 -> RFB_F12;
          case KeyEvent.VK_NUMPAD0 -> RFB_KP_0;
          case KeyEvent.VK_NUMPAD1 -> RFB_KP_1;
          case KeyEvent.VK_NUMPAD2 -> RFB_KP_2;
          case KeyEvent.VK_NUMPAD3 -> RFB_KP_3;
          case KeyEvent.VK_NUMPAD4 -> RFB_KP_4;
          case KeyEvent.VK_NUMPAD5 -> RFB_KP_5;
          case KeyEvent.VK_NUMPAD6 -> RFB_KP_6;
          case KeyEvent.VK_NUMPAD7 -> RFB_KP_7;
          case KeyEvent.VK_NUMPAD8 -> RFB_KP_8;
          case KeyEvent.VK_NUMPAD9 -> RFB_KP_9;
          case KeyEvent.VK_ADD -> RFB_KP_Add;
          case KeyEvent.VK_SUBTRACT -> RFB_KP_Subtract;
          case KeyEvent.VK_MULTIPLY -> RFB_KP_Multiply;
          case KeyEvent.VK_DIVIDE -> RFB_KP_Divide;
          case KeyEvent.VK_DECIMAL -> RFB_KP_Decimal;
          default -> 0;
        };
    if (special != 0) {
      return special;
    }

    char ch = e.getKeyChar();
    if (ch != KeyEvent.CHAR_UNDEFINED && !Character.isISOControl(ch)) {
      if (ch == '\u20AC') {
        return RFB_EuroSign;
      }
      if (ch <= 0xFF) {
        return ch;
      }
      return 0x01000000 | ch;
    }

    // Control combinations (e.g., Ctrl+C, Ctrl+V) produce control chars in getKeyChar()
    if (code >= KeyEvent.VK_A && code <= KeyEvent.VK_Z) {
      return e.isShiftDown() ? code : (code + 32);
    }
    if (code >= KeyEvent.VK_0 && code <= KeyEvent.VK_9) {
      return code;
    }
    return 0;
  }

  private synchronized void fire(KeyButtonEvent msg) {
    InputEventListener l = listener;
    if (l != null) {
      l.sendInputEvent(msg);
    }
  }
}
