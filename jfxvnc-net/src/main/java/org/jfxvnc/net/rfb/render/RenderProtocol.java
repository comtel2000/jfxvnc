package org.jfxvnc.net.rfb.render;

import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.render.rect.ImageRect;

public interface RenderProtocol {

  void render(ImageRect rect);

  void renderComplete(RenderCallback callback);

  void eventReceived(ServerDecoderEvent event);

  void exceptionCaught(Throwable t);

  void stateChanged(ProtocolState state);

  void registerInputEventListener(InputEventListener listener);
}
