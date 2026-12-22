package org.jfxvnc.net.rfb.codec.decoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import java.util.EnumMap;
import java.util.List;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ServerEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FrameDecoderHandler extends ByteToMessageDecoder {
  private static final Logger logger = LoggerFactory.getLogger(FrameDecoderHandler.class);

  private final EnumMap<ServerEvent, FrameDecoder> frameDecoder = new EnumMap<>(ServerEvent.class);

  enum State {
    NEXT,
    FRAME
  }

  private State state = State.NEXT;
  private ServerEvent serverEvent;

  public FrameDecoderHandler(PixelFormat pixelFormat) {
    frameDecoder.put(ServerEvent.SET_COLOR_MAP_ENTRIES, new ColourMapEntriesDecoder());
    frameDecoder.put(ServerEvent.BELL, new BellDecoder());
    frameDecoder.put(ServerEvent.SERVER_CUT_TEXT, new ServerCutTextDecoder());
    frameDecoder.put(ServerEvent.END_OF_CONTINUOUS_UPDATES, new EndOfContinuousUpdatesDecoder());
    frameDecoder.put(ServerEvent.FENCE, new FenceDecoder());
    frameDecoder.put(ServerEvent.CD_XVP, new XvpDecoder());
    frameDecoder.put(ServerEvent.FRAMEBUFFER_UPDATE, new FramebufferUpdateRectDecoder(pixelFormat));
  }

  public Encoding[] getSupportedEncodings() {
    return ((FramebufferUpdateRectDecoder) frameDecoder.get(ServerEvent.FRAMEBUFFER_UPDATE))
        .getSupportedEncodings();
  }

  public boolean isPixelFormatSupported() {
    return ((FramebufferUpdateRectDecoder) frameDecoder.get(ServerEvent.FRAMEBUFFER_UPDATE))
        .isPixelFormatSupported();
  }

  @Override
  protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!in.isReadable()) {
      return;
    }

    switch (state) {
      case NEXT -> {
        int msgType = in.getUnsignedByte(in.readerIndex());
        serverEvent = ServerEvent.valueOf(msgType);
        FrameDecoder decoder = frameDecoder.get(serverEvent);
        if (decoder == null) {
          logger.error("not handled server message type: {} ({})", serverEvent, msgType);
          in.skipBytes(in.readableBytes());
          return;
        }
        if (!decoder.decode(ctx, in, out)) {
          state = State.FRAME;
        }
      }
      case FRAME -> {
        FrameDecoder decoder = frameDecoder.get(serverEvent);
        if (decoder == null) {
          logger.error("not handled server message type: {}", serverEvent);
          in.skipBytes(in.readableBytes());
          state = State.NEXT;
          return;
        }
        if (decoder.decode(ctx, in, out)) {
          state = State.NEXT;
        }
      }
    }
  }

  @Override
  protected void handlerRemoved0(ChannelHandlerContext ctx) throws Exception {
    frameDecoder.values().forEach(FrameDecoder::close);
    super.handlerRemoved0(ctx);
  }
}
