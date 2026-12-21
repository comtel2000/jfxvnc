package org.jfxvnc.net.rfb.render.rect;

import org.jfxvnc.net.rfb.codec.Encoding;

public record CopyImageRect(int x, int y, int width, int height, int srcX, int srcY)
    implements ImageRect {

  @Override
  public Encoding encoding() {
    return Encoding.COPY_RECT;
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
