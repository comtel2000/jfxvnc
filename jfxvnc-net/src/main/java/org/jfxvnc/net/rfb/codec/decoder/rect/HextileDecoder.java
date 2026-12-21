package org.jfxvnc.net.rfb.codec.decoder.rect;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.render.rect.HextileImageRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HextileDecoder extends RawRectDecoder {

  private static final Logger logger = LoggerFactory.getLogger(HextileDecoder.class);

  enum State {
    INIT,
    INIT_PART,
    ADD_TILE,
    NEXT_TILE,
    RAW,
    BG_FILL,
    FG_FILL,
    INIT_SUBRECT,
    ANY_SUBRECT
  }

  private State state = State.INIT;

  public static final int RAW = 1;
  public static final int BG_FILL = 2;
  public static final int FG_FILL = 4;
  public static final int ANY_SUBRECT = 8;
  public static final int SUBRECT_COLORED = 16;

  private final int bytesPerPixel;

  private int yPos = 0;
  private int xPos = 0;

  private int partX;
  private int partY;
  private int partX2;
  private int partY2;
  private int partW;
  private int partH;
  private HextileImageRect imageRect;

  private int tileType;

  private ByteBuf frame;
  private int frameStartIndex;
  private int tileSize;

  private int bgColor;
  private int fgColor;

  private int subrectCount;
  private int subrectPos;
  private boolean subRectColored;

  public HextileDecoder(PixelFormat pixelFormat) {
    super(pixelFormat);
    this.bytesPerPixel = pixelFormat.bytePerPixel();
  }

  @Override
  public boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {

    if (state == State.INIT) {
      imageRect = new HextileImageRect(rect.x(), rect.y(), rect.width(), rect.height());
      xPos = rect.x();
      yPos = rect.y();
      state = State.INIT_PART;
    }

    if (state == State.INIT_PART) {
      if (!in.isReadable()) {
        return false;
      }
      partX = xPos;
      partY = yPos;
      partX2 = Math.min(xPos + 16, rect.x() + rect.width());
      partY2 = Math.min(yPos + 16, rect.y() + rect.height());
      partW = partX2 - partX;
      partH = partY2 - partY;
      tileType = in.readUnsignedByte();
      state = State.RAW;
    }

    if (state == State.RAW) {
      if ((tileType & RAW) != 0) {
        int pixels = partW * partH * bytesPerPixel;
        if (!in.isReadable(pixels)) {
          return false;
        }
        if (bytesPerPixel == 1) {
          frame = in.readRetainedSlice(pixels);
        } else {
          int pixelCount = pixels / 4;
          int size = pixelCount * 3;
          frame = ctx.alloc().buffer(size, size);
          if (bigEndian) {
            for (int i = 0; i < pixelCount; i++) {
              frame.writeMedium(in.readInt() >>> 8);
            }
          } else {
            for (int i = 0; i < pixelCount; i++) {
              frame.writeMedium(in.readIntLE());
            }
          }
        }
        logger.trace("hextile (raw): {}x{} {}", partW, partH, frame.readableBytes());
        imageRect
            .rects()
            .add(
                new RawImageRect(
                    partX, partY, partW, partH, frame, partW * Math.min(3, bytesPerPixel)));
        state = State.NEXT_TILE;
      } else {
        int pixels = partW * partH * bytesPerPixel;
        tileSize = bytesPerPixel == 1 ? pixels : (pixels * 3) / 4;
        frame = ctx.alloc().buffer(tileSize, tileSize);
        frameStartIndex = frame.readerIndex();
        state = State.BG_FILL;
      }
    }

    if (state == State.BG_FILL) {
      if ((tileType & BG_FILL) != 0) {
        if (!in.isReadable(bytesPerPixel)) {
          return false;
        }
        bgColor = readColor(in, bytesPerPixel, bigEndian);
      }
      if (bytesPerPixel == 1) {
        byte bgByte = (byte) bgColor;
        for (int i = 0; i < tileSize; i++) {
          frame.setByte(frameStartIndex + i, bgByte);
        }
      } else {
        int count = tileSize / 3;
        int color = bgColor;
        for (int i = 0; i < count; i++) {
          frame.setMedium(frameStartIndex + (i * 3), color);
        }
      }
      state = State.FG_FILL;
    }

    if (state == State.FG_FILL) {
      if ((tileType & FG_FILL) != 0) {
        if (!in.isReadable(bytesPerPixel)) {
          return false;
        }
        fgColor = readColor(in, bytesPerPixel, bigEndian);
      }
      state = State.INIT_SUBRECT;
    }

    if (state == State.INIT_SUBRECT) {
      subrectPos = 0;
      subrectCount = 0;
      if ((tileType & ANY_SUBRECT) != 0) {
        if (!in.isReadable()) {
          return false;
        }
        subrectCount = in.readUnsignedByte();
        subrectPos = 0;
        subRectColored = (tileType & SUBRECT_COLORED) != 0;
        logger.trace("hextile (anySubrects): {} {}", subrectCount, subRectColored);
        state = State.ANY_SUBRECT;
      } else {
        state = State.ADD_TILE;
      }
    }

    if (state == State.ANY_SUBRECT) {
      while (subrectPos < subrectCount && in.isReadable(subRectColored ? 2 + bytesPerPixel : 2)) {
        if (subRectColored) {
          fgColor = readColor(in, bytesPerPixel, bigEndian);
        }
        int xy = in.readUnsignedByte();
        int wh = in.readUnsignedByte();

        int x = (xy >> 4) & 15;
        int y = xy & 15;
        int w = ((wh >> 4) & 15) + 1;
        int h = (wh & 15) + 1;
        int index = y * partW + x;
        int rowAdd = partW - w;
        if (bytesPerPixel == 1) {
          byte fgByte = (byte) fgColor;
          for (int row = 0; row < h; row++) {
            for (int col = 0; col < w; col++) {
              frame.setByte(frameStartIndex + index++, fgByte);
            }
            index += rowAdd;
          }
        } else {
          int color = fgColor;
          for (int row = 0; row < h; row++) {
            for (int col = 0; col < w; col++) {
              frame.setMedium(frameStartIndex + (3 * index++), color);
            }
            index += rowAdd;
          }
        }
        subrectPos++;
      }
      if (subrectPos >= subrectCount) {
        state = State.ADD_TILE;
      }
    }
    if (state == State.ADD_TILE) {
      frame.writerIndex(frameStartIndex + tileSize);
      imageRect
          .rects()
          .add(
              new RawImageRect(
                  partX, partY, partW, partH, frame, partW * Math.min(3, bytesPerPixel)));
      state = State.NEXT_TILE;
    }

    if (state == State.NEXT_TILE) {
      if (partX2 == rect.x2() && partY2 == rect.y2()) {
        logger.trace("final rects: {}", imageRect);
        out.add(imageRect);
        state = State.INIT;
        return true;
      }
      if (partX2 == rect.x2()) {
        // new row
        yPos += 16;
        xPos = rect.x();
      } else {
        // new column
        xPos += 16;
      }
      state = State.INIT_PART;
    }
    return false;
  }

  private static int readColor(ByteBuf in, int bytesPerPixel, boolean bigEndian) {
    if (bytesPerPixel == 1) {
      return in.readUnsignedByte();
    }
    return bigEndian ? (in.readInt() >>> 8) : in.readIntLE();
  }

  @Override
  public void setRect(FrameRect rect) {
    this.rect = rect;
    this.capacity = 16 * 16 * 4 * bytesPerPixel;
  }

  @Override
  public void close() {
    if (frame != null && frame.refCnt() > 0) {
      frame.release();
      frame = null;
    }
    if (imageRect != null) {
      imageRect.release();
      imageRect = null;
    }
    state = State.INIT;
  }
}
