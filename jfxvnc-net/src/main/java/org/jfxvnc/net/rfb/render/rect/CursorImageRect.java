package org.jfxvnc.net.rfb.render.rect;

import io.netty.buffer.ByteBuf;
import org.jfxvnc.net.rfb.codec.Encoding;

public record CursorImageRect(int x, int y, int width, int height, ByteBuf pixels)
    implements ImageRect {

  public int hotspotX() {
    return x;
  }

  public int hotspotY() {
    return y;
  }

  @Override
  public Encoding encoding() {
    return Encoding.CURSOR;
  }

  @Override
  public boolean release() {
    return pixels == null || pixels.release();
  }

  @Override
  public boolean equals(Object obj) {
    return this == obj;
  }

  @Override
  public int hashCode() {
    return System.identityHashCode(this);
  }

  @Override
  public String toString() {
    return "CursorImageRect[hotspotX="
        + x
        + ", hotspotY="
        + y
        + ", width="
        + width
        + ", height="
        + height
        + ", pixels.capacity="
        + (pixels != null ? pixels.capacity() : "null")
        + "]";
  }
}
