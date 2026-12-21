package org.jfxvnc.net.rfb.codec.encoder;

public record PointerEvent(byte buttonMask, int xPos, int yPos) implements InputEvent {}
