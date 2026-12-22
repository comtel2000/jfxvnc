package org.jfxvnc.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.event.Event;
import javafx.scene.Group;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEvent;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonEvent;
import org.jfxvnc.net.rfb.codec.encoder.PointerEvent;
import org.jfxvnc.ui.control.VncImageView;
import org.junit.jupiter.api.Test;

class UiInputHandlersTest {

  @Test
  void pointerHandlerAppliesInitialZoomLevelImmediately() {
    PointerEventHandler handler = new PointerEventHandler();
    List<InputEvent> events = new ArrayList<>();
    handler.setInputEventListener(events::add);
    handler.enabledProperty().set(true);

    Group target = new Group();
    handler.register(target);

    // Zoom is already 0.5 BEFORE registerZoomLevel() is called (issue #98)
    SimpleDoubleProperty zoom = new SimpleDoubleProperty(0.5);
    handler.registerZoomLevel(zoom);

    Event.fireEvent(target, mouseMoved(target, 90, 45));
    assertEquals(1, events.size());
    PointerEvent first = assertInstanceOf(PointerEvent.class, events.get(0));
    assertEquals(180, first.xPos());
    assertEquals(90, first.yPos());

    // Subsequent zoom changes still update coordinates dynamically
    zoom.set(2.0);
    events.clear();
    Event.fireEvent(target, mouseMoved(target, 90, 45));
    PointerEvent second = assertInstanceOf(PointerEvent.class, events.get(0));
    assertEquals(45, second.xPos());
    assertEquals(22, second.yPos());

    handler.unregister(target);
  }

  @Test
  void mousePressAndDragEmitSinglePointerEventEach() {
    PointerEventHandler handler = new PointerEventHandler();
    List<InputEvent> events = new ArrayList<>();
    handler.setInputEventListener(events::add);
    handler.enabledProperty().set(true);

    Group target = new Group();
    handler.register(target);

    Event.fireEvent(target, mouseEvent(target, MouseEvent.MOUSE_PRESSED, 10, 20, true));
    assertEquals(1, events.size(), "MOUSE_PRESSED must emit exactly one PointerEvent");
    assertEquals(new PointerEvent((byte) 1, 10, 20), events.get(0));

    events.clear();
    Event.fireEvent(target, mouseEvent(target, MouseEvent.MOUSE_DRAGGED, 30, 40, true));
    assertEquals(1, events.size(), "MOUSE_DRAGGED must emit exactly one PointerEvent");
    assertEquals(new PointerEvent((byte) 1, 30, 40), events.get(0));

    events.clear();
    Event.fireEvent(target, mouseEvent(target, MouseEvent.MOUSE_RELEASED, 30, 40, false));
    assertEquals(1, events.size(), "MOUSE_RELEASED must emit exactly one PointerEvent");
    assertEquals(new PointerEvent((byte) 0, 30, 40), events.get(0));

    handler.unregister(target);
  }

  @Test
  void numpadDigitsAreNotDuplicated() {
    KeyButtonEventHandler handler = new KeyButtonEventHandler();
    List<InputEvent> events = new ArrayList<>();
    handler.setInputEventListener(events::add);

    // Typical JavaFX sequence for pressing Numpad 5: KEY_PRESSED -> KEY_TYPED -> KEY_RELEASED
    handler.sendKeyEvents(keyEvent(KeyEvent.KEY_PRESSED, "", "5", KeyCode.NUMPAD5, false));
    handler.sendKeyEvents(keyEvent(KeyEvent.KEY_TYPED, "5", "", KeyCode.UNDEFINED, false));
    handler.sendKeyEvents(keyEvent(KeyEvent.KEY_RELEASED, "", "5", KeyCode.NUMPAD5, false));

    assertEquals(2, events.size(), "Numpad digit should produce exactly 1 press and 1 release");
    assertEquals(new KeyButtonEvent(true, '5'), events.get(0));
    assertEquals(new KeyButtonEvent(false, '5'), events.get(1));
  }

  @Test
  void emptyCharacterAndTextDoNotThrow() {
    KeyButtonEventHandler handler = new KeyButtonEventHandler();
    List<InputEvent> events = new ArrayList<>();
    handler.setInputEventListener(events::add);

    assertDoesNotThrow(() -> {
      handler.sendKeyEvents(keyEvent(KeyEvent.KEY_TYPED, "", "", KeyCode.UNDEFINED, false));
      handler.sendKeyEvents(keyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.A, true));
      handler.sendKeyEvents(keyEvent(KeyEvent.KEY_RELEASED, "", "", KeyCode.A, false));
    });
    assertTrue(events.isEmpty());
  }

  @Test
  void keyHandlerBoundToNodeDoesNotStealEventsFromOtherNodes() {
    KeyButtonEventHandler handler = new KeyButtonEventHandler();
    List<InputEvent> events = new ArrayList<>();
    handler.setInputEventListener(events::add);
    handler.enabledProperty().set(true);

    Group vncNode = new Group();
    Group otherNode = new Group();
    handler.register(vncNode);

    KeyEvent onOther = keyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false);
    Event.fireEvent(otherNode, onOther);
    assertTrue(events.isEmpty(), "Sibling node events must not be captured");
    assertFalse(onOther.isConsumed());

    KeyEvent onVnc = keyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false);
    Event.fireEvent(vncNode, onVnc);
    assertEquals(1, events.size());

    handler.unregister(vncNode);
    events.clear();
    Event.fireEvent(vncNode, keyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false));
    assertTrue(events.isEmpty(), "Unregistered node must no longer receive key events");
  }

  @Test
  void vncImageViewDestroyUnregistersListenersAndClearsResources() {
    VncImageView view = new VncImageView();
    assertTrue(view.isFocusTraversable(), "VncImageView should be focus traversable for key input");

    List<InputEvent> events = new ArrayList<>();
    view.registerInputEventListener(events::add);

    Event.fireEvent(view, mouseMoved(view, 20, 30));
    assertFalse(events.isEmpty(), "Pointer event should be delivered before destroy()");

    view.destroy();
    events.clear();

    assertNull(view.getImage());
    Event.fireEvent(view, mouseMoved(view, 20, 30));
    assertTrue(events.isEmpty(), "No events should be delivered after destroy()");
  }

  private static MouseEvent mouseMoved(Object target, double x, double y) {
    return mouseEvent(target, MouseEvent.MOUSE_MOVED, x, y, false);
  }

  private static MouseEvent mouseEvent(
      Object target,
      javafx.event.EventType<MouseEvent> type,
      double x,
      double y,
      boolean primaryDown) {
    return new MouseEvent(
        target,
        null,
        type,
        x,
        y,
        x,
        y,
        primaryDown ? MouseButton.PRIMARY : MouseButton.NONE,
        primaryDown ? 1 : 0,
        false,
        false,
        false,
        false,
        primaryDown,
        false,
        false,
        false,
        false,
        false,
        null);
  }

  private static KeyEvent keyEvent(
      javafx.event.EventType<KeyEvent> type,
      String character,
      String text,
      KeyCode code,
      boolean ctrlDown) {
    return new KeyEvent(type, character, text, code, false, ctrlDown, false, false);
  }
}
