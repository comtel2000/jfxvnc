package org.jfxvnc.net.rfb.codec.handshaker.event;

public record SharedEvent(boolean shared) implements HandshakeEvent {}
