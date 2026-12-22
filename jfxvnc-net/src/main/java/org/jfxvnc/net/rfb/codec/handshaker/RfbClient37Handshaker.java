package org.jfxvnc.net.rfb.codec.handshaker;

import org.jfxvnc.net.rfb.codec.ProtocolVersion;

class RfbClient37Handshaker extends RfbClientHandshaker {

  public RfbClient37Handshaker(ProtocolVersion version) {
    super(version);
  }

  @Override
  public RfbClientDecoder newRfbClientDecoder() {
    return new RfbClient37Decoder();
  }

  @Override
  public RfbClientEncoder newRfbClientEncoder() {
    return new RfbClient38Encoder();
  }
}
