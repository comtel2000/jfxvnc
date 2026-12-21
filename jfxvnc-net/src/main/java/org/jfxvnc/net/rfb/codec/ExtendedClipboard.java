package org.jfxvnc.net.rfb.codec;

import io.netty.buffer.ByteBuf;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** RFB Extended Clipboard pseudo-encoding ({@code 0xC0A1E5CE}) constants and UTF-8/zlib helpers. */
public final class ExtendedClipboard {

  public static final int FORMAT_TEXT = 1 << 0;

  public static final int ACTION_CAPS = 1 << 24;
  public static final int ACTION_REQUEST = 1 << 25;
  public static final int ACTION_PEEK = 1 << 26;
  public static final int ACTION_NOTIFY = 1 << 27;
  public static final int ACTION_PROVIDE = 1 << 28;

  public static final int DEFAULT_MAX_TEXT_SIZE = 1024 * 1024;

  /** Pipeline user event fired when the server advertises Extended Clipboard CAPS. */
  public static final Object CAPS_NEGOTIATED = new Object();

  private ExtendedClipboard() {}

  public static void writeCaps(ByteBuf out) {
    int flags = FORMAT_TEXT | ACTION_CAPS | ACTION_REQUEST | ACTION_NOTIFY | ACTION_PROVIDE;
    out.writeByte(ClientEventType.CLIENT_CUT_TEXT);
    out.writeZero(3);
    out.writeInt(-8);
    out.writeInt(flags);
    out.writeInt(DEFAULT_MAX_TEXT_SIZE);
  }

  public static void writeRequest(ByteBuf out, int formats) {
    out.writeByte(ClientEventType.CLIENT_CUT_TEXT);
    out.writeZero(3);
    out.writeInt(-4);
    out.writeInt(formats | ACTION_REQUEST);
  }

  public static void writeProvideText(ByteBuf out, String text) {
    byte[] utf8 = (text != null ? text : "").getBytes(StandardCharsets.UTF_8);
    byte[] raw = new byte[4 + utf8.length + 1];
    ByteBuffer.wrap(raw).putInt(utf8.length + 1);
    System.arraycopy(utf8, 0, raw, 4, utf8.length);
    raw[4 + utf8.length] = 0;

    byte[] compressed = deflate(raw);
    out.writeByte(ClientEventType.CLIENT_CUT_TEXT);
    out.writeZero(3);
    out.writeInt(-(4 + compressed.length));
    out.writeInt(FORMAT_TEXT | ACTION_PROVIDE);
    out.writeBytes(compressed);
  }

  public static String decodeProvideText(byte[] compressed) throws DataFormatException {
    byte[] raw = inflate(compressed);
    if (raw.length < 4) {
      return "";
    }
    int len = ByteBuffer.wrap(raw, 0, 4).getInt();
    if (len <= 0) {
      return "";
    }
    int available = Math.min(len, raw.length - 4);
    if (available > 0 && raw[4 + available - 1] == 0) {
      available--;
    }
    return new String(raw, 4, available, StandardCharsets.UTF_8);
  }

  private static byte[] deflate(byte[] input) {
    Deflater deflater = new Deflater();
    try {
      deflater.setInput(input);
      deflater.finish();
      ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(64, input.length));
      byte[] buf = new byte[1024];
      while (!deflater.finished()) {
        int count = deflater.deflate(buf);
        if (count == 0 && deflater.needsInput()) {
          break;
        }
        baos.write(buf, 0, count);
      }
      return baos.toByteArray();
    } finally {
      deflater.end();
    }
  }

  private static byte[] inflate(byte[] compressed) throws DataFormatException {
    Inflater inflater = new Inflater();
    try {
      inflater.setInput(compressed);
      ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(64, compressed.length * 2));
      byte[] buf = new byte[1024];
      while (!inflater.finished()) {
        int count = inflater.inflate(buf);
        if (count == 0) {
          if (inflater.needsInput() || inflater.needsDictionary()) {
            break;
          }
        } else {
          baos.write(buf, 0, count);
        }
      }
      return baos.toByteArray();
    } finally {
      inflater.end();
    }
  }
}
