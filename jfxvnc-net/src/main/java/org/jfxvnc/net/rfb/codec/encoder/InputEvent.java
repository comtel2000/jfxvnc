package org.jfxvnc.net.rfb.codec.encoder;

public sealed interface InputEvent
    permits ClientCutText,
        EnableContinuousUpdatesEvent,
        ExtendedClientCutText,
        FenceEvent,
        KeyButtonEvent,
        PointerEvent,
        QemuExtendedKeyEvent,
        SetDesktopSizeEvent,
        XvpClientEvent {}
