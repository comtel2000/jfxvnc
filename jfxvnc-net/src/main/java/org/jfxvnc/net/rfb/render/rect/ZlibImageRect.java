package org.jfxvnc.net.rfb.render.rect;

import io.netty.buffer.ByteBuf;
import org.jfxvnc.net.rfb.codec.Encoding;

public record ZlibImageRect(int x, int y, int width, int height, ByteBuf pixels, int scanlineStride)
    implements ImageRect {

  @Override
  public Encoding encoding() {
    return Encoding.ZLIB;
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
    return "ZlibImageRect[x="
        + x
        + ", y="
        + y
        + ", width="
        + width
        + ", height="
        + height
        + ", pixels.capacity="
        + (pixels != null ? pixels.capacity() : "null")
        + ", scanlineStride="
        + scanlineStride
        + "]";
  }
}
