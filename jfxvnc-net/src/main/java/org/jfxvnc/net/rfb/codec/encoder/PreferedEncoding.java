package org.jfxvnc.net.rfb.codec.encoder;

import org.jfxvnc.net.rfb.codec.Encoding;

public record PreferedEncoding(Encoding[] encodings, int[] extraEncodingCodes) {

  public PreferedEncoding(Encoding[] encodings) {
    this(encodings, new int[0]);
  }
}
