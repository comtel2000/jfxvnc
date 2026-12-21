package org.jfxvnc.net.rfb.codec.decoder.rect;

import org.jfxvnc.net.rfb.codec.Encoding;

public record FrameRect(int x, int y, int width, int height, Encoding encoding) {

  public int x2() {
    return x + width;
  }

  public int y2() {
    return y + height;
  }
}
