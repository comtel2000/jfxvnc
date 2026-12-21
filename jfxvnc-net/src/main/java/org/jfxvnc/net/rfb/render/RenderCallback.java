package org.jfxvnc.net.rfb.render;

@FunctionalInterface
public interface RenderCallback {

  record Rect(int x, int y, int width, int height) {}

  default void renderComplete() {
    renderComplete(null);
  }

  void renderComplete(Rect rect);
}
