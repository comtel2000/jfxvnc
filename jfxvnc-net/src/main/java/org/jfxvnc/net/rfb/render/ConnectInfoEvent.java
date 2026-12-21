package org.jfxvnc.net.rfb.render;

import java.util.Arrays;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.security.SecurityType;

public record ConnectInfoEvent(
    String remoteAddress,
    String serverName,
    ProtocolVersion rfbProtocol,
    int frameWidth,
    int frameHeight,
    Encoding[] supportedEncodings,
    PixelFormat serverPF,
    PixelFormat clientPF,
    SecurityType security,
    String connectionType)
    implements ServerDecoderEvent {

  @Override
  public String toString() {
    return "ConnectInfoEvent[remoteAddress="
        + remoteAddress
        + ", serverName="
        + serverName
        + ", rfbProtocol="
        + rfbProtocol
        + ", frameWidth="
        + frameWidth
        + ", frameHeight="
        + frameHeight
        + ", supportedEncodings="
        + Arrays.toString(supportedEncodings)
        + ", serverPF="
        + serverPF
        + ", clientPF="
        + clientPF
        + ", security="
        + security
        + ", connectionType="
        + connectionType
        + "]";
  }
}
