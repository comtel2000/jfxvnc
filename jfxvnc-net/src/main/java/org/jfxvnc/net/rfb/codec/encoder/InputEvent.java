package org.jfxvnc.net.rfb.codec.encoder;

public sealed interface InputEvent permits ClientCutText, KeyButtonEvent, PointerEvent {}
