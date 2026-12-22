package org.jfxvnc.net.rfb.codec.decoder;

/**
 * Event emitted when the server sends a {@code PointerPos} ({@code -232}) pseudo-encoding update.
 */
public record PointerPosEvent(int x, int y) implements ServerDecoderEvent {}
