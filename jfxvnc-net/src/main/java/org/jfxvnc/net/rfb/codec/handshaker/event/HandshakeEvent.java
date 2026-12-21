package org.jfxvnc.net.rfb.codec.handshaker.event;

public sealed interface HandshakeEvent
    permits SecurityResultEvent, SecurityTypesEvent, ServerInitEvent, SharedEvent {}
