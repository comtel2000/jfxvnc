package org.jfxvnc.net.rfb.codec.handshaker.event;

import org.jfxvnc.net.rfb.codec.PixelFormat;

public record ServerInitEvent(
    int frameBufferWidth, int frameBufferHeight, PixelFormat pixelFormat, String serverName)
    implements HandshakeEvent {}
