package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.render.rect.ZlibImageRect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ZlibRectDecoder extends RawRectDecoder {

  private static final Logger logger = LoggerFactory.getLogger(ZlibRectDecoder.class);

  private final Inflater inflater;
  private boolean initialized;

  public ZlibRectDecoder(PixelFormat pixelFormat) {
    super(pixelFormat);
    this.initialized = false;
    this.inflater = new Inflater();
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
    if (!initialized) {
      if (!in.isReadable(4)) {
        return false;
      }
      capacity = (int) in.readUnsignedInt();
      initialized = true;
    }
    return super.decode(ctx, in, out);
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
  }

  @Override
  protected void sendRect(ChannelHandlerContext ctx, ByteBuf frame, List<Object> out) {
    initialized = false;
    if (frame.hasArray()) {
      inflater.setInput(frame.array(), frame.arrayOffset() + frame.readerIndex(), capacity);
      frame.skipBytes(capacity);
    } else {
      byte[] array = new byte[capacity];
      frame.readBytes(array);
      inflater.setInput(array);
    }

    int expectedLength = rect.width() * rect.height() * bpp;
    byte[] result = new byte[expectedLength];
    try {
      int offset = 0;
      while (offset < expectedLength && !inflater.needsInput()) {
        int count = inflater.inflate(result, offset, expectedLength - offset);
        if (count == 0) {
          break;
        }
        offset += count;
      }
      if (offset != expectedLength) {
        logger.error("incorrect zlib ({}/{})", offset, expectedLength);
        return;
      }

      if (bpp == 1) {
        ByteBuf pixels = ctx.alloc().buffer(expectedLength, expectedLength);
        pixels.writeBytes(result);
        out.add(
            new ZlibImageRect(
                rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width()));
        return;
      }

      int size = expectedLength - (expectedLength / 4);
      ByteBuf pixels = ctx.alloc().buffer(size, size);
      for (int i = 0; i < expectedLength; i += 4) {
        pixels.writeByte(result[i + redPos]);
        pixels.writeByte(result[i + 1]);
        pixels.writeByte(result[i + bluePos]);
      }
      out.add(
          new ZlibImageRect(
              rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width() * 3));

    } catch (DataFormatException e) {
      logger.error(e.getMessage(), e);
    }
  }

  @Override
  public void close() {
    inflater.end();
  }
}
