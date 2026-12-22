package org.jfxvnc.net.rfb.codec;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.jfxvnc.net.rfb.codec.decoder.EndOfContinuousUpdatesDecoder;
import org.jfxvnc.net.rfb.codec.decoder.FrameDecoderHandler;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.encoder.ClientCutText;
import org.jfxvnc.net.rfb.codec.encoder.EnableContinuousUpdatesEvent;
import org.jfxvnc.net.rfb.codec.encoder.ExtendedClientCutText;
import org.jfxvnc.net.rfb.codec.encoder.InputEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventEncoder;
import org.jfxvnc.net.rfb.codec.encoder.PixelFormatEncoder;
import org.jfxvnc.net.rfb.codec.encoder.PointerEvent;
import org.jfxvnc.net.rfb.codec.encoder.PreferedEncoding;
import org.jfxvnc.net.rfb.codec.encoder.PreferedEncodingEncoder;
import org.jfxvnc.net.rfb.codec.handshaker.event.ServerInitEvent;
import org.jfxvnc.net.rfb.exception.ConnectionException;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.jfxvnc.net.rfb.exception.VncException;
import org.jfxvnc.net.rfb.render.ConnectInfoEvent;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderCallback;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ProtocolHandler extends ChannelInboundHandlerAdapter {

  private static final Logger logger = LoggerFactory.getLogger(ProtocolHandler.class);

  private final ProtocolConfiguration config;
  private final RenderProtocol render;

  private ServerInitEvent serverInit;
  private int fbWidth;
  private int fbHeight;
  private volatile boolean extendedClipboardEnabled;
  private volatile boolean continuousUpdatesActive;
  private ProtocolState state = ProtocolState.HANDSHAKE_STARTED;
  private boolean exceptionReported;
  private long lastFbuRequestNanos;

  public ProtocolHandler(RenderProtocol render, ProtocolConfiguration config) {
    this.config = Objects.requireNonNull(config, "configuration must not be empty");
    this.render = Objects.requireNonNull(render, "render must not be empty");
  }

  @Override
  public void handlerAdded(ChannelHandlerContext ctx) {
    ChannelPipeline cp = ctx.pipeline();
    if (cp.get(ProtocolHandshakeHandler.class) == null) {
      cp.addBefore(ctx.name(), "rfb-handshake-handler", new ProtocolHandshakeHandler(config));
    }
  }

  @Override
  public void channelInactive(ChannelHandlerContext ctx) throws Exception {
    logger.debug("connection closed");
    if (state == ProtocolState.SECURITY_STARTED && !exceptionReported) {
      render.exceptionCaught(new ConnectionException(VncErrorCode.CONNECTION_CLOSED));
    }
    state = ProtocolState.CLOSED;
    render.stateChanged(ProtocolState.CLOSED);
    ctx.fireUserEventTriggered(ProtocolState.CLOSED);
    super.channelInactive(ctx);
  }

  @Override
  public void channelRead(final ChannelHandlerContext ctx, Object msg) throws Exception {
    switch (msg) {
      case DesktopSizeRect dsr -> {
        this.fbWidth = dsr.width();
        this.fbHeight = dsr.height();
        if (continuousUpdatesActive && ctx.channel().isActive()) {
          ctx.writeAndFlush(
              new EnableContinuousUpdatesEvent(true, 0, 0, fbWidth, fbHeight), ctx.voidPromise());
        }
        render.render(dsr);
      }
      case ImageRect rect -> render.render(rect);
      case ServerDecoderEvent event -> render.eventReceived(event);
      case ServerInitEvent init -> handleServerInit(ctx, init);
      default -> {
        logger.error("unknown message: {}", msg);
        ctx.fireChannelRead(msg);
      }
    }
  }

  private void handleServerInit(ChannelHandlerContext ctx, ServerInitEvent init) {
    this.serverInit = init;
    this.fbWidth = init.frameBufferWidth();
    this.fbHeight = init.frameBufferHeight();
    logger.debug("handshake completed with {}", serverInit);

    PixelFormat negotiatedPf =
        config.getClientPixelFormat() != null
            ? config.getClientPixelFormat()
            : serverInit.pixelFormat();

    FrameDecoderHandler frameHandler = new FrameDecoderHandler(negotiatedPf);
    if (!frameHandler.isPixelFormatSupported()) {
      exceptionCaught(
          ctx,
          new ProtocolException(
              VncErrorCode.PROTOCOL_UNSUPPORTED_PIXEL_FORMAT, negotiatedPf.bitPerPixel()));
      return;
    }

    ChannelPipeline cp = ctx.pipeline();

    cp.addBefore(ctx.name(), "rfb-encoding-encoder", new PreferedEncodingEncoder());
    PreferedEncoding prefEncodings = getPreferedEncodings(frameHandler.getSupportedEncodings());
    ctx.write(prefEncodings);

    cp.addBefore(ctx.name(), "rfb-pixelformat-encoder", new PixelFormatEncoder());
    ctx.write(negotiatedPf);
    ctx.flush();

    cp.addBefore(ctx.name(), "rfb-frame-handler", frameHandler);
    cp.addBefore(ctx.name(), "rfb-input-encoder", InputEventEncoder.INSTANCE);

    render.eventReceived(getConnectInfoEvent(ctx, prefEncodings, negotiatedPf));

    render.registerInputEventListener(event -> {
      if (!ctx.channel().isActive()) {
        return;
      }
      // Drop redundant hover pointer moves under outbound backpressure
      if (event instanceof PointerEvent(byte mask, int x, int y)
          && mask == 0
          && !ctx.channel().isWritable()) {
        return;
      }
      InputEvent outbound =
          (extendedClipboardEnabled && event instanceof ClientCutText(String text))
              ? new ExtendedClientCutText(text)
              : event;
      ctx.writeAndFlush(outbound, ctx.voidPromise());
    });

    logger.debug("request full framebuffer update");
    sendFramebufferUpdateRequest(
        ctx, false, 0, 0, serverInit.frameBufferWidth(), serverInit.frameBufferHeight());

    logger.trace("channel pipeline: {}", cp.names());
  }

  private ConnectInfoEvent getConnectInfoEvent(
      ChannelHandlerContext ctx, PreferedEncoding enc, PixelFormat negotiatedPf) {
    String remote =
        ctx.channel().remoteAddress() != null
            ? ctx.channel().remoteAddress().toString().substring(1)
            : "unknown";
    return new ConnectInfoEvent(
        remote,
        serverInit.serverName(),
        config.getVersion(),
        serverInit.frameBufferWidth(),
        serverInit.frameBufferHeight(),
        enc.encodings(),
        serverInit.pixelFormat(),
        negotiatedPf,
        config.getSecurity(),
        config.isSsl() ? "SSL" : "TCP (standard)");
  }

  public PreferedEncoding getPreferedEncodings(Encoding[] supported) {
    Encoding[] enc =
        Arrays.stream(supported)
            .filter(value ->
                switch (value) {
                  case TIGHT -> config.isTightEnc();
                  case COPY_RECT -> config.isCopyRectEnc();
                  case RRE -> config.isRreEnc();
                  case HEXTILE -> config.isHextileEnc();
                  case ZRLE -> config.isZrleEnc();
                  case RAW -> config.isRawEnc();
                  case CURSOR, CURSOR_WITH_ALPHA, X_CURSOR -> config.isClientCursor();
                  case POINTER_POS -> config.isPointerPos();
                  case DESKTOP_NAME -> config.isDesktopName();
                  case QEMU_EXTENDED_KEY_EVENT -> config.isQemuExtendedKeyEvent();
                  case QEMU_LED_STATE -> config.isQemuLedState();
                  case QEMU_POINTER_MOTION_CHANGE -> config.isQemuPointerMotionChange();
                  case DESKTOP_SIZE -> config.isDesktopSize();
                  case LAST_RECT -> config.isLastRect();
                  case EXTENDED_DESKTOP_SIZE -> config.isExtendedDesktopSize();
                  case XVP -> config.isXvp();
                  case FENCE, CONTINUOUS_UPDATES -> config.isContinuousUpdates();
                  case EXTENDED_CLIPBOARD -> config.isExtendedClipboard();
                  case ZLIB -> config.isZlibEnc();
                  default -> true;
                })
            .toArray(Encoding[]::new);

    List<Integer> extraCodes = new ArrayList<>(4);
    if (config.isTightEnc()) {
      if (config.getTightCompressionLevel() >= 0) {
        extraCodes.add(Encoding.compressionLevel(config.getTightCompressionLevel()));
      }
      if (config.getFineGrainedJpegQuality() >= 0) {
        extraCodes.add(Encoding.fineGrainedJpegQuality(config.getFineGrainedJpegQuality()));
      } else if (config.getTightJpegQuality() >= 0) {
        extraCodes.add(Encoding.jpegQualityLevel(config.getTightJpegQuality()));
      }
      if (config.getTightSubsampling() != 0) {
        extraCodes.add(Encoding.subsamplingLevel(config.getTightSubsampling()));
      }
    }
    int[] extra = extraCodes.stream().mapToInt(Integer::intValue).toArray();

    logger.info("encodings: {} extra: {}", Arrays.toString(enc), Arrays.toString(extra));
    return new PreferedEncoding(enc, extra);
  }

  public void sendFramebufferUpdateRequest(
      ChannelHandlerContext ctx, boolean incremental, int x, int y, int w, int h) {
    ByteBuf buf = ctx.alloc().buffer(10, 10);
    buf.writeByte(ClientEventType.FRAMEBUFFER_UPDATE_REQUEST);
    buf.writeByte(incremental ? 1 : 0);
    buf.writeShort(x);
    buf.writeShort(y);
    buf.writeShort(w);
    buf.writeShort(h);
    ctx.writeAndFlush(buf, ctx.voidPromise());
  }

  @Override
  public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
    exceptionReported = true;
    VncException vncCause = VncException.from(cause, config.getHost(), config.getPort());
    logger.error(vncCause.getMessage(), vncCause);
    render.exceptionCaught(vncCause);
    ctx.close();
  }

  @Override
  public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
    logger.trace("user event: {}", evt);
    if (evt == ExtendedClipboard.CAPS_NEGOTIATED) {
      this.extendedClipboardEnabled = true;
    } else if (evt == org.jfxvnc.net.rfb.codec.encoder.QemuExtendedKeyEvent.SUPPORTED) {
      logger.debug("Server confirmed QEMU Extended Key Event (-258) support");
    } else if (evt == EndOfContinuousUpdatesDecoder.CONTINUOUS_UPDATES_SUPPORTED) {
      if (config.isContinuousUpdates() && !continuousUpdatesActive && fbWidth > 0 && fbHeight > 0) {
        this.continuousUpdatesActive = true;
        ctx.writeAndFlush(
            new EnableContinuousUpdatesEvent(true, 0, 0, fbWidth, fbHeight), ctx.voidPromise());
      }
    } else if (evt instanceof ProtocolState uvent) {
      state = uvent;
      if (uvent == ProtocolState.FBU_REQUEST) {
        render.renderComplete(rect -> scheduleNextFbuRequest(ctx, rect));
      }
      render.stateChanged(uvent);
    }
    super.userEventTriggered(ctx, evt);
  }

  private void scheduleNextFbuRequest(ChannelHandlerContext ctx, RenderCallback.Rect rect) {
    if (continuousUpdatesActive) {
      return;
    }
    if (!ctx.executor().inEventLoop()) {
      ctx.executor().execute(() -> scheduleNextFbuRequest(ctx, rect));
      return;
    }
    if (!ctx.channel().isActive() || serverInit == null) {
      return;
    }
    int targetFps = config.getTargetFps();
    if (targetFps > 0 && lastFbuRequestNanos > 0) {
      long minIntervalNanos = 1_000_000_000L / targetFps;
      long remainingNanos = minIntervalNanos - (System.nanoTime() - lastFbuRequestNanos);
      if (remainingNanos > 500_000L) {
        ctx.executor()
            .schedule(() -> sendIncrementalFbu(ctx, rect), remainingNanos, TimeUnit.NANOSECONDS);
        return;
      }
    }
    sendIncrementalFbu(ctx, rect);
  }

  private void sendIncrementalFbu(ChannelHandlerContext ctx, RenderCallback.Rect rect) {
    if (!ctx.channel().isActive() || serverInit == null) {
      return;
    }
    lastFbuRequestNanos = System.nanoTime();
    if (rect != null) {
      sendFramebufferUpdateRequest(ctx, true, rect.x(), rect.y(), rect.width(), rect.height());
    } else {
      sendFramebufferUpdateRequest(ctx, true, 0, 0, fbWidth, fbHeight);
    }
  }
}
