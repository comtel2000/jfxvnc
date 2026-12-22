package org.jfxvnc.net.rfb.codec.encoder;

/**
 * QEMU Extended Key Event client message (message type {@code 255}, submessage {@code 0}) carrying
 * both an X11 keysym and an XT/AT hardware scancode ({@code keycode}) for layout-independent VM
 * input (QEMU/KVM/Proxmox/TigerVNC).
 */
public record QemuExtendedKeyEvent(boolean down, int keysym, int keycode) implements InputEvent {

  /** Netty user event fired when the server confirms {@code -258} QEMU Extended Key support. */
  public static final Object SUPPORTED = new Object();

  public static final int SUBMESSAGE_EXTENDED_KEY = 0;
}
