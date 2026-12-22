package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.EnumMap;
import java.util.List;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.ServerEvent;
import org.jfxvnc.net.rfb.codec.decoder.rect.CopyRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.CursorRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.CursorWithAlphaRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.DesktopNameRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.DesktopSizeRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.ExtendedDesktopSizeRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.FrameRect;
import org.jfxvnc.net.rfb.codec.decoder.rect.FrameRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.HextileDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.PointerPosRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.QemuExtendedKeyEventDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.QemuLedStateRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.QemuPointerMotionChangeRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.RawRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.RreRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.TightRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.UnknownRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.XCursorRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.ZlibRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.ZrleRectDecoder;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class FramebufferUpdateRectDecoder implements FrameDecoder {

  private static final Logger logger = LoggerFactory.getLogger(FramebufferUpdateRectDecoder.class);

  private final PixelFormat pixelFormat;

  private int numberRects, currentRect;

  private final EnumMap<Encoding, FrameRectDecoder> frameRectDecoder =
      new EnumMap<>(Encoding.class);

  private State state;

  private FrameRect rect;

  enum State {
    INIT,
    NEW_RECT,
    READ_RECT
  }

  public FramebufferUpdateRectDecoder(PixelFormat pixelFormat) {
    this.pixelFormat = pixelFormat;
    this.state = State.INIT;
    registerFrameRectDecoder();
  }

  private void registerFrameRectDecoder() {
    frameRectDecoder.put(Encoding.TIGHT, new TightRectDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.ZRLE, new ZrleRectDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.HEXTILE, new HextileDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.COPY_RECT, new CopyRectDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.RRE, new RreRectDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.ZLIB, new ZlibRectDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.RAW, new RawRectDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.CURSOR_WITH_ALPHA, new CursorWithAlphaRectDecoder());
    frameRectDecoder.put(Encoding.CURSOR, new CursorRectDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.X_CURSOR, new XCursorRectDecoder());
    frameRectDecoder.put(Encoding.POINTER_POS, new PointerPosRectDecoder());
    frameRectDecoder.put(Encoding.DESKTOP_NAME, new DesktopNameRectDecoder());
    frameRectDecoder.put(Encoding.QEMU_EXTENDED_KEY_EVENT, new QemuExtendedKeyEventDecoder());
    frameRectDecoder.put(Encoding.QEMU_LED_STATE, new QemuLedStateRectDecoder());
    frameRectDecoder.put(
        Encoding.QEMU_POINTER_MOTION_CHANGE, new QemuPointerMotionChangeRectDecoder());
    frameRectDecoder.put(Encoding.DESKTOP_SIZE, new DesktopSizeRectDecoder(pixelFormat));
    frameRectDecoder.put(Encoding.EXTENDED_DESKTOP_SIZE, new ExtendedDesktopSizeRectDecoder());
    frameRectDecoder.put(Encoding.UNKNOWN, new UnknownRectDecoder(pixelFormat));
  }

  public Encoding[] getSupportedEncodings() {
    return new Encoding[] {
      Encoding.TIGHT,
      Encoding.ZRLE,
      Encoding.HEXTILE,
      Encoding.COPY_RECT,
      Encoding.RRE,
      Encoding.ZLIB,
      Encoding.RAW,
      Encoding.CURSOR_WITH_ALPHA,
      Encoding.CURSOR,
      Encoding.X_CURSOR,
      Encoding.POINTER_POS,
      Encoding.DESKTOP_NAME,
      Encoding.QEMU_EXTENDED_KEY_EVENT,
      Encoding.QEMU_LED_STATE,
      Encoding.QEMU_POINTER_MOTION_CHANGE,
      Encoding.DESKTOP_SIZE,
      Encoding.LAST_RECT,
      Encoding.EXTENDED_DESKTOP_SIZE,
      Encoding.XVP,
      Encoding.FENCE,
      Encoding.CONTINUOUS_UPDATES,
      Encoding.EXTENDED_CLIPBOARD
    };
  }

  public boolean isPixelFormatSupported() {
    int bpp = pixelFormat.bytePerPixel();
    boolean supported = bpp == 1 || bpp == 2 || bpp == 4;
    logger.debug("is pixelformat supported ({} bpp): {}", pixelFormat.bitPerPixel(), supported);
    return supported;
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf m, List<Object> out) throws Exception {

    if (state == State.INIT) {
      if (!m.isReadable()) {
        return false;
      }
      if (m.getByte(m.readerIndex()) != ServerEvent.FRAMEBUFFER_UPDATE.getType()) {
        logger.error("no FBU type!!! {}", m.getByte(m.readerIndex()));
        ctx.fireChannelReadComplete();
        return false;
      }
      if (!m.isReadable(4)) {
        return false;
      }
      m.skipBytes(2); // message-type + padding
      numberRects = m.readUnsignedShort();
      currentRect = 0;
      if (logger.isTraceEnabled()) {
        logger.trace("number of rectangles: {}", numberRects);
      }
      if (numberRects < 1) {
        return true;
      }
      state = State.NEW_RECT;
    }

    while (true) {
      if (state == State.NEW_RECT) {
        if (!readRect(ctx, m, out)) {
          return false;
        }
        if (rect.encoding() == Encoding.LAST_RECT) {
          state = State.INIT;
          flushAndRequestNextFbu(ctx, out);
          return true;
        }
        state = State.READ_RECT;
      }

      FrameRectDecoder dec = frameRectDecoder.get(rect.encoding());
      if (dec == null) {
        throw new ProtocolException(VncErrorCode.PROTOCOL_UNSUPPORTED_ENCODING, rect.encoding());
      }
      dec.setRect(rect);
      if (!dec.decode(ctx, m, out)) {
        return false;
      }

      if (currentRect == numberRects) {
        state = State.INIT;
        flushAndRequestNextFbu(ctx, out);
        return true;
      }

      state = State.NEW_RECT;
    }
  }

  private void flushAndRequestNextFbu(ChannelHandlerContext ctx, List<Object> out) {
    for (int i = 0; i < out.size(); i++) {
      ctx.fireChannelRead(out.get(i));
    }
    out.clear();
    ctx.fireUserEventTriggered(ProtocolState.FBU_REQUEST);
  }

  private boolean readRect(ChannelHandlerContext ctx, ByteBuf m, List<Object> out) {
    if (!m.isReadable(12)) {
      return false;
    }
    int x = m.readUnsignedShort();
    int y = m.readUnsignedShort();
    int w = m.readUnsignedShort();
    int h = m.readUnsignedShort();
    int enc = m.readInt();

    rect = new FrameRect(x, y, w, h, Encoding.valueOf(enc));
    currentRect++;
    if (logger.isTraceEnabled()) {
      logger.trace("{}of{} - ({}) {}", currentRect, numberRects, rect, enc);
    }

    if (rect.encoding() == Encoding.LAST_RECT
        || rect.encoding() == Encoding.DESKTOP_NAME
        || rect.encoding() == Encoding.QEMU_EXTENDED_KEY_EVENT
        || rect.encoding() == Encoding.QEMU_LED_STATE
        || rect.encoding() == Encoding.QEMU_POINTER_MOTION_CHANGE
        || rect.encoding() == Encoding.POINTER_POS
        || rect.encoding() == Encoding.CURSOR
        || rect.encoding() == Encoding.X_CURSOR) {
      return true;
    }

    if (w == 0 || h == 0) {
      if (currentRect == numberRects) {
        state = State.INIT;
        flushAndRequestNextFbu(ctx, out);
        return true;
      }
      return false;
    }
    return true;
  }

  @Override
  public void close() {
    frameRectDecoder.values().forEach(FrameRectDecoder::close);
  }
}
