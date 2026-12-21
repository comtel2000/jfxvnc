package org.jfxvnc.net.rfb.codec.encoder;

import java.util.EventListener;

public interface InputEventListener extends EventListener {

  void sendInputEvent(InputEvent event);
}
