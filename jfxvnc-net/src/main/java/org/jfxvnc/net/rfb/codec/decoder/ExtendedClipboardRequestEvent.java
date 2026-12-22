package org.jfxvnc.net.rfb.codec.decoder;

/**
 * Event emitted when the server sends an Extended Clipboard {@code ACTION_REQUEST} or {@code
 * ACTION_PEEK} message.
 *
 * @param flags raw Extended Clipboard flags word
 * @param formats requested/peeked format bitmask (low 24 bits)
 * @param isPeek {@code true} for {@code ACTION_PEEK}, {@code false} for {@code ACTION_REQUEST}
 */
public record ExtendedClipboardRequestEvent(int flags, int formats, boolean isPeek)
    implements ServerDecoderEvent {}
