package org.jfxvnc.net.rfb.render.rect;

import org.jfxvnc.net.rfb.codec.Encoding;

public sealed interface ImageRect
    permits RawImageRect,
        ZlibImageRect,
        CopyImageRect,
        CursorImageRect,
        DesktopSizeRect,
        HextileImageRect {

  Encoding encoding();

  int x();

  int y();

  int width();

  int height();

  default boolean release() {
    return true;
  }
}
