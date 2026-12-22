package org.jfxvnc.ui.control;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.junit.jupiter.api.Test;

class VncImageViewBacklogTest {

  @Test
  void desktopSizeRectRecalculatesFitHeightWithCurrentZoom() {
    VncImageView view = new VncImageView();
    view.zoomLevelProperty().set(0.5);

    view.enqueueRect(new DesktopSizeRect(0, 0, 1280, 720));
    view.drainPendingRects();
    assertNotNull(view.getImage());
    assertEquals(720.0, view.getImage().getHeight(), 0.001);
    assertEquals(360.0, view.getFitHeight(), 0.001);

    // Remote desktop resolution changes -> fitHeight must update to stay aligned with zoom
    view.enqueueRect(new DesktopSizeRect(0, 0, 1920, 1080));
    view.drainPendingRects();
    assertEquals(1080.0, view.getImage().getHeight(), 0.001);
    assertEquals(540.0, view.getFitHeight(), 0.001);

    view.destroy();
  }

  @Test
  void pendingRectsQueueIsBoundedReleasesEvictedBuffersAndDrainsInBatches() {
    VncImageView view = new VncImageView();
    view.enqueueRect(new DesktopSizeRect(0, 0, 16, 16));
    view.drainPendingRects();

    int total = VncImageView.MAX_PENDING_RECTS + 50;
    List<ByteBuf> buffers = new ArrayList<>(total);
    for (int i = 0; i < total; i++) {
      ByteBuf buf = Unpooled.buffer(3).writeZero(3);
      buffers.add(buf);
      view.enqueueRect(new RawImageRect(0, 0, 1, 1, buf, 3));
    }

    // Queue must not exceed MAX_PENDING_RECTS and evicted buffers must be released
    assertEquals(VncImageView.MAX_PENDING_RECTS, view.pendingRectCount());
    for (int i = 0; i < 50; i++) {
      assertEquals(0, buffers.get(i).refCnt(), "Evicted rect buffer #" + i + " must be released");
    }

    // One drain pulse must process at most MAX_RECTS_PER_PULSE rects
    view.drainPendingRects();
    assertEquals(
        VncImageView.MAX_PENDING_RECTS - VncImageView.MAX_RECTS_PER_PULSE, view.pendingRectCount());

    // Enqueueing a DesktopSizeRect must clear and release all superseded pending rects
    view.enqueueRect(new DesktopSizeRect(0, 0, 32, 32));
    assertEquals(1, view.pendingRectCount());
    for (ByteBuf buf : buffers) {
      assertEquals(0, buf.refCnt(), "All superseded buffers must be released on DesktopSizeRect");
    }

    view.destroy();
    assertEquals(0, view.pendingRectCount());
  }

  @Test
  void emptyOrFullyTransparentCursorFallsBackToDefaultInsteadOfInvisible() {
    VncImageView view = new VncImageView();
    view.setUseClientCursor(true);
    view.enqueueRect(new DesktopSizeRect(0, 0, 16, 16));
    view.drainPendingRects();

    // 0x0 cursor (sent by TightVNC when clearing/resetting cursor) -> Cursor.DEFAULT
    view.enqueueRect(
        new org.jfxvnc.net.rfb.render.rect.CursorImageRect(0, 0, 0, 0, Unpooled.buffer(0)));
    view.drainPendingRects();
    assertEquals(javafx.scene.Cursor.DEFAULT, view.getCursor());

    // 2x2 all-transparent cursor -> Cursor.DEFAULT (never invisible)
    ByteBuf transparent = Unpooled.buffer(16).writeZero(16);
    view.enqueueRect(new org.jfxvnc.net.rfb.render.rect.CursorImageRect(0, 0, 2, 2, transparent));
    view.drainPendingRects();
    assertEquals(javafx.scene.Cursor.DEFAULT, view.getCursor());
    assertEquals(0, transparent.refCnt());

    view.destroy();
  }
}
