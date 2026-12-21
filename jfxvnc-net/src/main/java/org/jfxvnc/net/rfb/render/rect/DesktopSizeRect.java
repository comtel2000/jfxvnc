package org.jfxvnc.net.rfb.render.rect;

import org.jfxvnc.net.rfb.codec.Encoding;

public record DesktopSizeRect(int x, int y, int width, int height) implements ImageRect {

  @Override
  public Encoding encoding() {
    return Encoding.DESKTOP_SIZE;
  }

  @Override
  public boolean equals(Object obj) {
    return this == obj;
  }

  @Override
  public int hashCode() {
    return System.identityHashCode(this);
  }
}
