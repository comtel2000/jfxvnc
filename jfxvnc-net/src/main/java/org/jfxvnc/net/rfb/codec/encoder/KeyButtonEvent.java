package org.jfxvnc.net.rfb.codec.encoder;

public record KeyButtonEvent(boolean isDown, int key) implements InputEvent {}
