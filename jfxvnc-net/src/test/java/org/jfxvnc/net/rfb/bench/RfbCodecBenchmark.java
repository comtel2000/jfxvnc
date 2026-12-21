package org.jfxvnc.net.rfb.bench;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.MessageToByteEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.Encoding;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.decoder.rect.CursorRectDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.FrameRect;
import org.jfxvnc.net.rfb.codec.decoder.rect.HextileDecoder;
import org.jfxvnc.net.rfb.codec.decoder.rect.RawRectDecoder;
import org.jfxvnc.net.rfb.codec.encoder.ClientCutText;
import org.jfxvnc.net.rfb.codec.encoder.InputEventEncoder;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonEvent;
import org.jfxvnc.net.rfb.codec.encoder.PointerEvent;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;
import org.jfxvnc.net.rfb.render.rect.HextileImageRect;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH microbenchmarks comparing jfxvnc 2.x codec and Netty pipeline optimizations against faithful
 * 1.x baseline implementations on the same JVM and allocator.
 *
 * <p>Run via {@code mise run bench}.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
@State(Scope.Thread)
public class RfbCodecBenchmark {

  private static final PixelFormat PF_32 = PixelFormat.RGB_888;
  private static final PixelFormat PF_8 = new PixelFormat(8, 8, false, false, 0, 0, 0, 0, 0, 0);

  private static final FrameRect RAW_RECT_128 = new FrameRect(0, 0, 128, 128, Encoding.RAW);
  private static final FrameRect CURSOR_RECT_32 = new FrameRect(16, 16, 32, 32, Encoding.CURSOR);
  private static final FrameRect HEXTILE_RECT_64 = new FrameRect(0, 0, 64, 64, Encoding.HEXTILE);

  private static final PointerEvent POINTER_EVENT = new PointerEvent((byte) 1, 640, 480);
  private static final KeyButtonEvent KEY_EVENT = new KeyButtonEvent(true, 0x0041);

  private EmbeddedChannel codecChannel;
  private ChannelHandlerContext ctx;

  private EmbeddedChannel v1InputChannel;
  private EmbeddedChannel v2InputChannel;

  private RawRectDecoder v2Raw32Decoder;
  private RawRectDecoder v2Raw8Decoder;
  private CursorRectDecoder v2CursorDecoder;
  private HextileDecoder v2HextileDecoder;

  private V1RawRectDecoder v1Raw32Decoder;
  private V1RawRectDecoder v1Raw8Decoder;
  private V1CursorRectDecoder v1CursorDecoder;
  private V1HextileDecoder v1HextileDecoder;

  private ByteBuf raw32Input;
  private ByteBuf raw8Input;
  private ByteBuf cursorInput;
  private ByteBuf hextileInput;

  private List<Object> out;

  @Setup(Level.Trial)
  public void setup() {
    codecChannel = new EmbeddedChannel();
    codecChannel.pipeline().addLast("bench", new ChannelInboundHandlerAdapter());
    ctx = codecChannel.pipeline().context("bench");

    v1InputChannel =
        new EmbeddedChannel(
            new V1KeyButtonEventEncoder(),
            new V1PointerEventEncoder(),
            new V1ClientCutTextEncoder());
    v2InputChannel = new EmbeddedChannel(InputEventEncoder.INSTANCE);

    v2Raw32Decoder = new RawRectDecoder(PF_32);
    v2Raw32Decoder.setRect(RAW_RECT_128);

    v2Raw8Decoder = new RawRectDecoder(PF_8);
    v2Raw8Decoder.setRect(RAW_RECT_128);

    v2CursorDecoder = new CursorRectDecoder(PF_32);
    v2CursorDecoder.setRect(CURSOR_RECT_32);

    v2HextileDecoder = new HextileDecoder(PF_32);
    v2HextileDecoder.setRect(HEXTILE_RECT_64);

    v1Raw32Decoder = new V1RawRectDecoder(PF_32);
    v1Raw32Decoder.setRect(RAW_RECT_128);

    v1Raw8Decoder = new V1RawRectDecoder(PF_8);
    v1Raw8Decoder.setRect(RAW_RECT_128);

    v1CursorDecoder = new V1CursorRectDecoder(PF_32);
    v1CursorDecoder.setRect(CURSOR_RECT_32);

    v1HextileDecoder = new V1HextileDecoder(PF_32);
    v1HextileDecoder.setRect(HEXTILE_RECT_64);

    Random rnd = new Random(42L);

    byte[] raw32Bytes = new byte[128 * 128 * 4];
    rnd.nextBytes(raw32Bytes);
    raw32Input = Unpooled.directBuffer(raw32Bytes.length).writeBytes(raw32Bytes);

    byte[] raw8Bytes = new byte[128 * 128];
    rnd.nextBytes(raw8Bytes);
    raw8Input = Unpooled.directBuffer(raw8Bytes.length).writeBytes(raw8Bytes);

    int cursorPixelBytes = 32 * 32 * 4;
    int cursorMaskBytes = ((32 + 7) / 8) * 32;
    byte[] cursorBytes = new byte[cursorPixelBytes + cursorMaskBytes];
    rnd.nextBytes(cursorBytes);
    cursorInput = Unpooled.directBuffer(cursorBytes.length).writeBytes(cursorBytes);

    hextileInput = buildHextile64x64Payload(rnd);

    out = new ArrayList<>(2);
  }

  @TearDown(Level.Trial)
  public void tearDown() {
    raw32Input.release();
    raw8Input.release();
    cursorInput.release();
    hextileInput.release();
    codecChannel.finishAndReleaseAll();
    v1InputChannel.finishAndReleaseAll();
    v2InputChannel.finishAndReleaseAll();
  }

  private static ByteBuf buildHextile64x64Payload(Random rnd) {
    ByteBuf buf = Unpooled.directBuffer(16 * 1024);
    byte[] tileRaw = new byte[16 * 16 * 4];
    for (int tile = 0; tile < 16; tile++) {
      int mode = tile % 4;
      if (mode == 0) {
        // RAW tile (4 of 16 tiles)
        buf.writeByte(HextileDecoder.RAW);
        rnd.nextBytes(tileRaw);
        buf.writeBytes(tileRaw);
      } else if (mode == 1) {
        // BG_FILL + FG_FILL + 4 monochrome subrects
        buf.writeByte(HextileDecoder.BG_FILL | HextileDecoder.FG_FILL | HextileDecoder.ANY_SUBRECT);
        buf.writeInt(0x11223300);
        buf.writeInt(0xAABBCC00);
        buf.writeByte(4);
        buf.writeByte(0x00).writeByte(0x33); // (0,0) 4x4
        buf.writeByte(0x44).writeByte(0x33); // (4,4) 4x4
        buf.writeByte(0x88).writeByte(0x33); // (8,8) 4x4
        buf.writeByte(0xCC).writeByte(0x33); // (12,12) 4x4
      } else {
        // BG_FILL + 3 colored subrects
        buf.writeByte(
            HextileDecoder.BG_FILL | HextileDecoder.ANY_SUBRECT | HextileDecoder.SUBRECT_COLORED);
        buf.writeInt(0x20304000);
        buf.writeByte(3);
        buf.writeInt(0xFF000000).writeByte(0x11).writeByte(0x52); // (1,1) 6x3
        buf.writeInt(0x00FF0000).writeByte(0x26).writeByte(0x73); // (2,6) 8x4
        buf.writeInt(0x0000FF00).writeByte(0x8A).writeByte(0x64); // (8,10) 7x5
      }
    }
    return buf;
  }

  // --- 1. RAW 32bpp -> 24bpp RGB (128x128) ---

  @Benchmark
  public void v1_raw32bpp_128x128(Blackhole bh) throws Exception {
    raw32Input.readerIndex(0);
    v1Raw32Decoder.decode(ctx, raw32Input, out);
    consumeAndRelease(bh);
  }

  @Benchmark
  public void v2_raw32bpp_128x128(Blackhole bh) throws Exception {
    raw32Input.readerIndex(0);
    v2Raw32Decoder.decode(ctx, raw32Input, out);
    consumeAndRelease(bh);
  }

  // --- 2. RAW 8bpp (128x128) ---

  @Benchmark
  public void v1_raw8bpp_128x128(Blackhole bh) throws Exception {
    raw8Input.readerIndex(0);
    v1Raw8Decoder.decode(ctx, raw8Input, out);
    consumeAndRelease(bh);
  }

  @Benchmark
  public void v2_raw8bpp_128x128(Blackhole bh) throws Exception {
    raw8Input.readerIndex(0);
    v2Raw8Decoder.decode(ctx, raw8Input, out);
    consumeAndRelease(bh);
  }

  // --- 3. Cursor 32x32 + bitmask ---

  @Benchmark
  public void v1_cursor32x32(Blackhole bh) throws Exception {
    cursorInput.readerIndex(0);
    v1CursorDecoder.decode(ctx, cursorInput, out);
    consumeAndRelease(bh);
  }

  @Benchmark
  public void v2_cursor32x32(Blackhole bh) throws Exception {
    cursorInput.readerIndex(0);
    v2CursorDecoder.decode(ctx, cursorInput, out);
    consumeAndRelease(bh);
  }

  // --- 4. Hextile 64x64 (16 mixed tiles) ---

  @Benchmark
  public void v1_hextile64x64(Blackhole bh) throws Exception {
    hextileInput.readerIndex(0);
    while (!v1HextileDecoder.decode(ctx, hextileInput, out)) {
      // process next tile
    }
    consumeAndRelease(bh);
  }

  @Benchmark
  public void v2_hextile64x64(Blackhole bh) throws Exception {
    hextileInput.readerIndex(0);
    while (!v2HextileDecoder.decode(ctx, hextileInput, out)) {
      // process next tile
    }
    consumeAndRelease(bh);
  }

  // --- 5. Outbound Input Event Pipeline (PointerEvent + KeyButtonEvent) ---

  @Benchmark
  public void v1_inputEventPipeline(Blackhole bh) {
    v1InputChannel.writeOutbound(POINTER_EVENT, KEY_EVENT);
    drainOutbound(v1InputChannel, bh);
  }

  @Benchmark
  public void v2_inputEventPipeline(Blackhole bh) {
    v2InputChannel.writeOutbound(POINTER_EVENT, KEY_EVENT);
    drainOutbound(v2InputChannel, bh);
  }

  private void consumeAndRelease(Blackhole bh) {
    ImageRect rect = (ImageRect) out.remove(0);
    bh.consume(rect);
    rect.release();
  }

  private static void drainOutbound(EmbeddedChannel ch, Blackhole bh) {
    ByteBuf buf;
    while ((buf = ch.readOutbound()) != null) {
      bh.consume(buf.readableBytes());
      buf.release();
    }
  }

  // =========================================================================
  // Faithful 1.x baseline implementations (extracted from git branch 1.x)
  // =========================================================================

  private static class V1RawRectDecoder {
    protected final boolean bigEndian;
    protected final int bpp;
    protected final int redPos;
    protected final int bluePos;
    protected final PixelFormat pixelFormat;
    protected int capacity;
    protected FrameRect rect;

    V1RawRectDecoder(PixelFormat pixelFormat) {
      this.pixelFormat = pixelFormat;
      this.bigEndian = pixelFormat.bigEndian();
      this.redPos = bigEndian ? 0 : 2;
      this.bluePos = bigEndian ? 2 : 0;
      this.bpp = pixelFormat.bytePerPixel();
    }

    void setRect(FrameRect rect) {
      this.rect = rect;
      this.capacity = rect.width() * rect.height() * bpp;
    }

    boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
      if (!in.isReadable(capacity)) {
        return false;
      }
      sendRect(ctx, in, out);
      return true;
    }

    protected void sendRect(ChannelHandlerContext ctx, ByteBuf frame, List<Object> out) {
      if (bpp == 1) {
        ByteBuf pixels = ctx.alloc().buffer(capacity);
        frame.readBytes(pixels);
        out.add(
            new RawImageRect(
                rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width()));
        return;
      }
      int size = (capacity * 3) / 4;
      ByteBuf pixels = ctx.alloc().buffer(size);
      byte[] buffer = new byte[3];
      while (pixels.isWritable(3)) {
        buffer[redPos] = frame.readByte();
        buffer[1] = frame.readByte();
        buffer[bluePos] = frame.readByte();
        pixels.writeBytes(buffer);
        frame.skipBytes(1);
      }
      out.add(
          new RawImageRect(
              rect.x(), rect.y(), rect.width(), rect.height(), pixels, rect.width() * 3));
    }
  }

  private static final class V1CursorRectDecoder extends V1RawRectDecoder {
    private int bitMaskLength;

    V1CursorRectDecoder(PixelFormat pixelFormat) {
      super(pixelFormat);
    }

    @Override
    void setRect(FrameRect rect) {
      this.rect = rect;
      this.bitMaskLength = Math.floorDiv(rect.width() + 7, 8) * rect.height();
      this.capacity = (rect.width() * rect.height() * bpp) + bitMaskLength;
    }

    @Override
    protected void sendRect(ChannelHandlerContext ctx, ByteBuf frame, List<Object> out) {
      ByteBuf pixels = ctx.alloc().buffer(capacity - bitMaskLength);
      int[] buffer = new int[3];
      while (pixels.isWritable(4)) {
        buffer[redPos] = frame.readUnsignedByte();
        buffer[1] = frame.readUnsignedByte();
        buffer[bluePos] = frame.readUnsignedByte();
        pixels.writeInt(
            (buffer[0] << pixelFormat.redShift())
                | (buffer[1] << pixelFormat.greenShift())
                | (buffer[2] << pixelFormat.blueShift())
                | 0xff000000);
        frame.skipBytes(1);
      }
      if (bitMaskLength > 0) {
        ByteBuf bitmask = frame.readSlice(bitMaskLength);
        int maskBytesPerRow = Math.floorDiv((rect.width() + 7), 8);
        IntStream.range(0, rect.height())
            .forEach(y ->
                IntStream.range(0, rect.width())
                    .filter(x -> {
                      int offset = y * maskBytesPerRow + Math.floorDiv(x, 8);
                      return (bitmask.getByte(offset) & (1 << 7 - Math.floorMod(x, 8))) == 0;
                    })
                    .forEach(x -> pixels.setInt((y * rect.width() + x) * 4, 0)));
      }
      out.add(new CursorImageRect(rect.x(), rect.y(), rect.width(), rect.height(), pixels));
    }
  }

  private static final class V1HextileDecoder extends V1RawRectDecoder {
    private enum State {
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
    private final int bytesPerPixel;
    private int yPos;
    private int xPos;
    private V1HextileRect partRect;
    private HextileImageRect imageRect;
    private int tileType;
    private ByteBuf frame;
    private int frameStartIndex;
    private final byte[] bg = new byte[3];
    private final byte[] fg = new byte[3];
    private int subrectCount;
    private int subrectPos;
    private boolean subRectColored;

    V1HextileDecoder(PixelFormat pixelFormat) {
      super(pixelFormat);
      this.bytesPerPixel = pixelFormat.bytePerPixel();
    }

    @Override
    boolean decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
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
        partRect =
            new V1HextileRect(
                xPos,
                yPos,
                Math.min(xPos + 16, rect.x() + rect.width()),
                Math.min(yPos + 16, rect.y() + rect.height()));
        tileType = in.readUnsignedByte();
        state = State.RAW;
      }

      int partW = partRect.x2 - partRect.x;
      int partH = partRect.y2 - partRect.y;
      int pixels = partW * partH * bytesPerPixel;

      if (state == State.RAW) {
        if ((tileType & HextileDecoder.RAW) != 0) {
          if (!in.isReadable(pixels)) {
            return false;
          }
          int size = (pixels * 3) / 4;
          frame = ctx.alloc().buffer(size);
          byte[] buffer = new byte[3];
          while (frame.isWritable()) {
            buffer[redPos] = in.readByte();
            buffer[1] = in.readByte();
            buffer[bluePos] = in.readByte();
            frame.writeBytes(buffer);
            in.skipBytes(1);
          }
          imageRect
              .rects()
              .add(new RawImageRect(partRect.x, partRect.y, partW, partH, frame, partW * 3));
          state = State.NEXT_TILE;
        } else {
          frame = ctx.alloc().buffer((pixels * 3) / 4);
          frameStartIndex = frame.readerIndex();
          state = State.BG_FILL;
        }
      }

      if (state == State.BG_FILL) {
        if ((tileType & HextileDecoder.BG_FILL) != 0) {
          if (!in.isReadable(bytesPerPixel)) {
            return false;
          }
          readColor(in, bg, redPos, bluePos);
        }
        for (int i = frameStartIndex; i < frame.capacity() / 3; i++) {
          frame.setBytes(frameStartIndex + (i * 3), bg);
        }
        state = State.FG_FILL;
      }

      if (state == State.FG_FILL) {
        if ((tileType & HextileDecoder.FG_FILL) != 0) {
          if (!in.isReadable(bytesPerPixel)) {
            return false;
          }
          readColor(in, fg, redPos, bluePos);
        }
        state = State.INIT_SUBRECT;
      }

      if (state == State.INIT_SUBRECT) {
        subrectPos = 0;
        subrectCount = 0;
        if ((tileType & HextileDecoder.ANY_SUBRECT) != 0) {
          if (!in.isReadable()) {
            return false;
          }
          subrectCount = in.readUnsignedByte();
          subRectColored = (tileType & HextileDecoder.SUBRECT_COLORED) != 0;
          state = State.ANY_SUBRECT;
        } else {
          state = State.ADD_TILE;
        }
      }

      if (state == State.ANY_SUBRECT) {
        while (subrectPos < subrectCount && in.isReadable(subRectColored ? 2 + bytesPerPixel : 2)) {
          if (subRectColored) {
            readColor(in, fg, redPos, bluePos);
          }
          int xy = in.readUnsignedByte();
          int wh = in.readUnsignedByte();
          int x = (xy >> 4) & 15;
          int y = xy & 15;
          int w = ((wh >> 4) & 15) + 1;
          int h = (wh & 15) + 1;
          int index = y * partW + x;
          int rowAdd = partW - w;
          for (int row = 0; row < h; row++) {
            for (int col = 0; col < w; col++) {
              frame.setBytes(frameStartIndex + (3 * index++), fg);
            }
            index += rowAdd;
          }
          subrectPos++;
        }
        if (subrectPos >= subrectCount) {
          state = State.ADD_TILE;
        }
      }

      if (state == State.ADD_TILE) {
        frame.writerIndex(frame.capacity());
        imageRect
            .rects()
            .add(new RawImageRect(partRect.x, partRect.y, partW, partH, frame, partW * 3));
        state = State.NEXT_TILE;
      }

      if (state == State.NEXT_TILE) {
        if (partRect.x2 == rect.x2() && partRect.y2 == rect.y2()) {
          out.add(imageRect);
          state = State.INIT;
          return true;
        }
        if (partRect.x2 == rect.x2()) {
          yPos += 16;
          xPos = rect.x();
        } else {
          xPos += 16;
        }
        state = State.INIT_PART;
      }
      return false;
    }

    private static final class V1HextileRect {
      final int x, y, x2, y2;

      V1HextileRect(int x, int y, int x2, int y2) {
        this.x = x;
        this.y = y;
        this.x2 = x2;
        this.y2 = y2;
      }
    }

    private static void readColor(ByteBuf in, byte[] buffer, int redPos, int bluePos) {
      buffer[redPos] = in.readByte();
      buffer[1] = in.readByte();
      buffer[bluePos] = in.readByte();
      in.skipBytes(1);
    }
  }

  private static final class V1PointerEventEncoder extends MessageToByteEncoder<PointerEvent> {
    @Override
    protected void encode(ChannelHandlerContext ctx, PointerEvent msg, ByteBuf out) {
      ByteBuf buf = ctx.alloc().buffer(6);
      try {
        buf.writeByte(ClientEventType.POINTER_EVENT);
        buf.writeByte(msg.buttonMask());
        buf.writeShort(msg.xPos());
        buf.writeShort(msg.yPos());
        out.writeBytes(buf);
      } finally {
        buf.release();
      }
    }
  }

  private static final class V1KeyButtonEventEncoder extends MessageToByteEncoder<KeyButtonEvent> {
    @Override
    protected void encode(ChannelHandlerContext ctx, KeyButtonEvent msg, ByteBuf out) {
      ByteBuf buf = ctx.alloc().buffer(8);
      try {
        buf.writeByte(ClientEventType.KEY_EVENT);
        buf.writeBoolean(msg.isDown());
        buf.writeZero(2);
        buf.writeInt(msg.key());
        out.writeBytes(buf);
      } finally {
        buf.release();
      }
    }
  }

  private static final class V1ClientCutTextEncoder extends MessageToByteEncoder<ClientCutText> {
    @Override
    protected void encode(ChannelHandlerContext ctx, ClientCutText msg, ByteBuf out) {
      byte[] bytes = msg.text().getBytes(StandardCharsets.ISO_8859_1);
      ByteBuf buf = ctx.alloc().buffer(8 + bytes.length);
      try {
        buf.writeByte(ClientEventType.CLIENT_CUT_TEXT);
        buf.writeZero(3);
        buf.writeInt(bytes.length);
        buf.writeBytes(bytes);
        out.writeBytes(buf);
      } finally {
        buf.release();
      }
    }
  }
}
