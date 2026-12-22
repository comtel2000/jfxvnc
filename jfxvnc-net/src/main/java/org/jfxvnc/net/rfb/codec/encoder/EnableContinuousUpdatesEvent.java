package org.jfxvnc.net.rfb.codec.encoder;

/** RFB {@code EnableContinuousUpdates} (message type {@code 150}) client message. */
public record EnableContinuousUpdatesEvent(boolean enable, int x, int y, int width, int height)
    implements InputEvent {}
