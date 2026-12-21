package org.jfxvnc.net.rfb.codec.encoder;

/** UTF-8 Extended Clipboard ({@code 0xC0A1E5CE}) client cut-text event. */
public record ExtendedClientCutText(String text) implements InputEvent {}
