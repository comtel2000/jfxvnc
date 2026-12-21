package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;

public record ColourMapEvent(int firstColor, int numberOfColor, ByteBuf colors)
    implements ServerDecoderEvent {

  public boolean release() {
    return colors == null || colors.release();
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
    return "ColourMapEvent[firstColor="
        + firstColor
        + ", numberOfColor="
        + numberOfColor
        + ", colors.capacity="
        + (colors != null ? colors.capacity() : -1)
        + "]";
  }
}
