package org.jfxvnc.ui.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent;
import org.jfxvnc.net.rfb.render.rect.CopyImageRect;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.jfxvnc.net.rfb.render.rect.HextileImageRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.jfxvnc.net.rfb.render.rect.ZlibImageRect;
import org.junit.jupiter.api.Test;

class VncRenderServiceTest {

  @Test
  void zoomLevelMinMax() {
    VncRenderService service = new VncRenderService(null);

    assertEquals(1.0, service.zoomLevelProperty().get(), 0.01);
    service.zoomLevelProperty().set(0.0);
    assertNotEquals(0.0, service.zoomLevelProperty().get(), 0.01);
    service.zoomLevelProperty().set(Double.MAX_VALUE);
    assertNotEquals(Double.MAX_VALUE, service.zoomLevelProperty().get(), 0.01);
    service.zoomLevelProperty().set(1.1);
    assertEquals(1.1, service.zoomLevelProperty().get(), 0.01);
  }

  @Test
  void imagePropertyListenerHandlesReleasedBuffersAndConsecutiveRects() {
    VncRenderService service = new VncRenderService(null);
    List<ByteBuf> allocated = new ArrayList<>();

    // Simulate VncImageView releasing each rect's ByteBuf before JavaFX property listeners compare
    // oldValue.equals(newValue) on the subsequent frame (e.g. InfoViewPresenter statistics).
    service.setEventConsumer((event, rect) -> {
      if (rect != null) {
        rect.release();
      }
    });

    AtomicInteger listenerCount = new AtomicInteger();
    service.imageProperty().addListener((obs, oldRect, newRect) -> listenerCount.incrementAndGet());

    // Consecutive RawImageRects with identical geometry
    service.render(new RawImageRect(0, 0, 4, 4, alloc(allocated, 48), 12));
    service.render(new RawImageRect(0, 0, 4, 4, alloc(allocated, 48), 12));

    // Consecutive ZlibImageRects
    service.render(new ZlibImageRect(0, 0, 4, 4, alloc(allocated, 48), 12));
    service.render(new ZlibImageRect(0, 0, 4, 4, alloc(allocated, 48), 12));

    // Consecutive CursorImageRects
    service.render(new CursorImageRect(8, 8, 16, 16, alloc(allocated, 1024)));
    service.render(new CursorImageRect(8, 8, 16, 16, alloc(allocated, 1024)));

    // Consecutive HextileImageRects containing released child RawImageRects
    HextileImageRect h1 = new HextileImageRect(0, 0, 16, 16);
    h1.rects().add(new RawImageRect(0, 0, 16, 16, alloc(allocated, 768), 48));
    HextileImageRect h2 = new HextileImageRect(0, 0, 16, 16);
    h2.rects().add(new RawImageRect(0, 0, 16, 16, alloc(allocated, 768), 48));
    service.render(h1);
    service.render(h2);

    // Consecutive identical CopyImageRects (e.g. repeated scroll) and DesktopSizeRects
    service.render(new CopyImageRect(0, 0, 100, 100, 0, 16));
    service.render(new CopyImageRect(0, 0, 100, 100, 0, 16));
    service.render(new DesktopSizeRect(0, 0, 1280, 720));
    service.render(new DesktopSizeRect(0, 0, 1280, 720));

    assertEquals(12, listenerCount.get());
    for (ByteBuf buf : allocated) {
      assertEquals(0, buf.refCnt(), "All ByteBufs must be released cleanly");
    }
  }

  @Test
  void colourMapPropertyListenerHandlesReleasedBuffers() {
    VncRenderService service = new VncRenderService(null);
    List<ByteBuf> allocated = new ArrayList<>();

    service.setEventConsumer((event, rect) -> {
      if (event instanceof ColourMapEvent cm) {
        cm.release();
      }
    });

    AtomicInteger listenerCount = new AtomicInteger();
    service
        .colourMapEventProperty()
        .addListener((obs, oldVal, newVal) -> listenerCount.incrementAndGet());

    service.eventReceived(new ColourMapEvent(0, 1, alloc(allocated, 6)));
    service.eventReceived(new ColourMapEvent(0, 1, alloc(allocated, 6)));

    assertEquals(2, listenerCount.get());
    for (ByteBuf buf : allocated) {
      assertEquals(0, buf.refCnt(), "All ColourMapEvent ByteBufs must be released cleanly");
    }
  }

  private static ByteBuf alloc(List<ByteBuf> tracker, int bytes) {
    ByteBuf buf = Unpooled.buffer(bytes).writeZero(bytes);
    tracker.add(buf);
    return buf;
  }
}
