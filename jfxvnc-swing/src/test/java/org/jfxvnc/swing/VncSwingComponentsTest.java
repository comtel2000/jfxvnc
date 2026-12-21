package org.jfxvnc.swing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPanel;
import org.jfxvnc.net.rfb.codec.encoder.InputEvent;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonEvent;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonMap;
import org.jfxvnc.swing.control.VncFramebuffer;
import org.jfxvnc.swing.control.VncPanel;
import org.junit.jupiter.api.Test;

class VncSwingComponentsTest {

  @Test
  void framebufferBlitCopyAndDirtyCoalescing() {
    VncFramebuffer fb = new VncFramebuffer(4, 4);
    assertNotNull(fb.consumeDirtyRegion());
    assertNull(fb.consumeDirtyRegion());

    ByteBuf rgb = Unpooled.wrappedBuffer(new byte[] {(byte) 0xFF, 0x00, 0x10});
    try {
      fb.blitRgb24(1, 1, 1, 1, rgb);
    } finally {
      rgb.release();
    }
    assertEquals(0xFFFF0010, fb.pixels()[1 * 4 + 1]);

    fb.copyRect(1, 1, 2, 2, 1, 1);
    assertEquals(0xFFFF0010, fb.pixels()[2 * 4 + 2]);

    Rectangle dirty = fb.consumeDirtyRegion();
    assertEquals(new Rectangle(1, 1, 2, 2), dirty);
    assertNull(fb.consumeDirtyRegion());
  }

  @Test
  void vncPanelTargetRectScaling() {
    Rectangle fit = VncPanel.computeTargetRect(800, 600, 1600, 900, true, 1.0);
    assertEquals(800, fit.width);
    assertEquals(450, fit.height);
    assertEquals(0, fit.x);
    assertEquals(75, fit.y);

    Rectangle zoomed = VncPanel.computeTargetRect(1000, 1000, 400, 200, false, 2.0);
    assertEquals(800, zoomed.width);
    assertEquals(400, zoomed.height);
  }

  @Test
  void swingKeyMapperAndCtrlAltDelete() {
    JPanel dummy = new JPanel();
    KeyEvent esc =
        new KeyEvent(
            dummy, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED);
    assertEquals(KeyButtonMap.RFB_Escape, SwingKeyButtonEventHandler.mapToKeySym(esc));

    KeyEvent rightShift =
        new KeyEvent(
            dummy,
            KeyEvent.KEY_PRESSED,
            0,
            0,
            KeyEvent.VK_SHIFT,
            KeyEvent.CHAR_UNDEFINED,
            KeyEvent.KEY_LOCATION_RIGHT);
    assertEquals(KeyButtonMap.RFB_Shift_R, SwingKeyButtonEventHandler.mapToKeySym(rightShift));

    List<InputEvent> sent = new ArrayList<>();
    SwingKeyButtonEventHandler handler = new SwingKeyButtonEventHandler();
    handler.setInputEventListener(sent::add);
    handler.sendCtrlAltDelete();
    assertEquals(6, sent.size());
    assertEquals(KeyButtonMap.RFB_Control_L, ((KeyButtonEvent) sent.get(0)).key());
    assertEquals(KeyButtonMap.RFB_Delete, ((KeyButtonEvent) sent.get(2)).key());
  }

  @Test
  void cursorPreparationPadsWithoutStretchingOnWindows() {
    BufferedImage small = new BufferedImage(12, 16, BufferedImage.TYPE_INT_ARGB);
    small.setRGB(11, 15, 0xFFFF0000);

    // Windows reports 32x32 best cursor size; 12x16 must be padded 1:1, not stretched
    VncPanel.PreparedCursor padded =
        VncPanel.prepareCursorImage(small, 3, 4, new Dimension(32, 32));
    assertEquals(32, padded.image().getWidth());
    assertEquals(32, padded.image().getHeight());
    assertEquals(new Point(3, 4), padded.hotspot());
    assertEquals(0xFFFF0000, padded.image().getRGB(11, 15));
    assertEquals(0x00000000, padded.image().getRGB(31, 31));

    // Oversized 64x64 cursor into 32x32 max must scale down proportionally
    BufferedImage large = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
    VncPanel.PreparedCursor scaled =
        VncPanel.prepareCursorImage(large, 10, 20, new Dimension(32, 32));
    assertEquals(32, scaled.image().getWidth());
    assertEquals(32, scaled.image().getHeight());
    assertEquals(new Point(5, 10), scaled.hotspot());
  }
}
