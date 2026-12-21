package org.jfxvnc.net.rfb.codec.decoder;

public record ServerCutTextEvent(String text) implements ServerDecoderEvent {}
