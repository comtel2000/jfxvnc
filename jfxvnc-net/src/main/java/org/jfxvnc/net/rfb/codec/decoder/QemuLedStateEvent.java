package org.jfxvnc.net.rfb.codec.decoder;

/**
 * Event emitted when the server sends a QEMU LED State ({@code -261}) pseudo-encoding update.
 *
 * @param state bitmask: bit 0 = Scroll Lock, bit 1 = Num Lock, bit 2 = Caps Lock
 */
public record QemuLedStateEvent(int state) implements ServerDecoderEvent {

  public static final int SCROLL_LOCK = 1 << 0;
  public static final int NUM_LOCK = 1 << 1;
  public static final int CAPS_LOCK = 1 << 2;

  public boolean isScrollLock() {
    return (state & SCROLL_LOCK) != 0;
  }

  public boolean isNumLock() {
    return (state & NUM_LOCK) != 0;
  }

  public boolean isCapsLock() {
    return (state & CAPS_LOCK) != 0;
  }
}
