package org.jfxvnc.net.rfb.codec.decoder;

/**
 * Emitted when the server sends a {@code DesktopName} ({@code -307}) pseudo-encoding rectangle
 * updating the remote desktop title dynamically.
 */
public record DesktopNameEvent(String name) implements ServerDecoderEvent {}
