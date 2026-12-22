package org.jfxvnc.net.rfb.codec.decoder;

/**
 * Event emitted when the server sends a QEMU Pointer Motion Change ({@code -257}) pseudo-encoding.
 *
 * @param relative {@code true} if the server expects relative pointer motion deltas
 */
public record QemuPointerMotionChangeEvent(boolean relative) implements ServerDecoderEvent {}
