package org.jfxvnc.net.rfb.render;

import org.jfxvnc.net.rfb.codec.Encoding;

/** Immutable snapshot of live VNC session telemetry. */
public record VncStats(
    long rectsDecoded, long framesCompleted, double framesPerSecond, Encoding lastEncoding) {
  public static final VncStats EMPTY = new VncStats(0, 0, 0.0, Encoding.UNKNOWN);
}
