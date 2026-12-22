package org.jfxvnc.net.rfb.codec.security.tls;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.ReplayingDecoder;
import java.util.List;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityTypesEvent;
import org.jfxvnc.net.rfb.codec.security.RfbSecurityDecoder;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.codec.security.TlsContextSupport;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decodes RFB standalone TLS security type ({@code 18}): upgrades the pipeline to TLS, then reads
 * the inner security types list and emits {@link SecurityTypesEvent} for negotiation over TLS.
 */
public class TlsSecurityDecoder extends ReplayingDecoder<TlsSecurityDecoder.State>
    implements RfbSecurityDecoder {

  private static final Logger logger = LoggerFactory.getLogger(TlsSecurityDecoder.class);

  enum State {
    INNER_SEC_TYPES
  }

  private final ProtocolConfiguration config;

  public TlsSecurityDecoder() {
    this(null);
  }

  public TlsSecurityDecoder(ProtocolConfiguration config) {
    super(State.INNER_SEC_TYPES);
    this.config = config;
  }

  @Override
  public void handlerAdded(ChannelHandlerContext ctx) throws Exception {
    TlsContextSupport.installTlsIfAbsent(ctx, "rfb-tls-ssl", config);
    logger.debug("installed TLS handler for RFB security type 18");
    super.handlerAdded(ctx);
  }

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    int count = in.readUnsignedByte();
    if (count == 0) {
      throw new AuthenticationException(VncErrorCode.AUTH_NO_SECURITY_TYPES);
    }
    SecurityType[] innerTypes = new SecurityType[count];
    for (int i = 0; i < count; i++) {
      innerTypes[i] = SecurityType.valueOf(in.readUnsignedByte());
    }
    ChannelPipeline p = ctx.pipeline();
    if (p.get("rfb-security-encoder") != null) {
      p.remove("rfb-security-encoder");
    }
    p.remove(this);
    out.add(new SecurityTypesEvent(true, innerTypes));
  }
}
