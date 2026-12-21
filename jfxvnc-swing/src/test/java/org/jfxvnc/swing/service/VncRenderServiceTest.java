package org.jfxvnc.swing.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class VncRenderServiceTest {

  @Test
  void zoomLevelMinMax() {
    VncRenderService service = new VncRenderService(null);

    assertEquals(1.0, service.getZoomLevel(), 0.01);
    service.setZoomLevel(0.0);
    assertNotEquals(0.0, service.getZoomLevel(), 0.01);
    service.setZoomLevel(Double.MAX_VALUE);
    assertNotEquals(Double.MAX_VALUE, service.getZoomLevel(), 0.01);
    service.setZoomLevel(1.1);
    assertEquals(1.1, service.getZoomLevel(), 0.01);
  }
}
