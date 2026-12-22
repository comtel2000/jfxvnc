package org.jfxvnc.net.rfb.codec.security.tls;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityEncoder;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityMessage;

/** No-op encoder placeholder for RFB standalone TLS security type ({@code 18}). */
public class TlsSecurityEncoder extends MessageToByteEncoder<RfbSecurityMessage>
    implements RfbSecurityEncoder {

  @Override
  protected void encode(ChannelHandlerContext ctx, RfbSecurityMessage msg, ByteBuf out) {
    // TLS handshake is driven by Netty's SslHandler; inner auth installs its own encoder.
  }
}
