package org.jfxvnc.app;

/** Non-Application launcher entry point for shaded/classpath OpenJFX execution. */
public final class VncClientLauncher {

  private VncClientLauncher() {}

  public static void main(String[] args) {
    VncClientApp.main(args);
  }
}
