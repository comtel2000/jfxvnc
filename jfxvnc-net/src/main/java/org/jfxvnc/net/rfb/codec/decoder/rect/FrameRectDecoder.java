package org.jfxvnc.net.rfb.codec.decoder.rect;

import org.jfxvnc.net.rfb.codec.decoder.FrameDecoder;

public interface FrameRectDecoder extends FrameDecoder {

  void setRect(FrameRect rect);
}
