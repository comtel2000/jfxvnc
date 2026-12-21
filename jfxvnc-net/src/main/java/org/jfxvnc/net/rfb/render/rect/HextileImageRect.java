package org.jfxvnc.net.rfb.render.rect;

import java.util.ArrayList;
import java.util.List;
import org.jfxvnc.net.rfb.codec.Encoding;

public record HextileImageRect(int x, int y, int width, int height, List<RawImageRect> rects)
    implements ImageRect {

  public HextileImageRect(int x, int y, int width, int height) {
    this(x, y, width, height, new ArrayList<>());
  }

  @Override
  public Encoding encoding() {
    return Encoding.HEXTILE;
  }

  @Override
  public boolean release() {
    for (RawImageRect r : rects) {
      r.release();
    }
    return true;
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
    return "HextileImageRect[x="
        + x
        + ", y="
        + y
        + ", width="
        + width
        + ", height="
        + height
        + ", rects.count="
        + (rects != null ? rects.size() : "null")
        + "]";
  }
}
