package org.jfxvnc.net.rfb.codec.encoder;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import java.nio.charset.StandardCharsets;
import org.jfxvnc.net.rfb.codec.ClientEventType;
import org.jfxvnc.net.rfb.codec.ExtendedClipboard;

/**
 * Unified {@link ChannelHandler.Sharable} encoder for all sealed {@link InputEvent} types,
 * replacing three separate pipeline hops with a single zero-allocation dispatch.
 */
@ChannelHandler.Sharable
public final class InputEventEncoder extends MessageToByteEncoder<InputEvent> {

  public static final InputEventEncoder INSTANCE = new InputEventEncoder();

  @Override
  protected void encode(ChannelHandlerContext ctx, InputEvent msg, ByteBuf out) {
    switch (msg) {
      case KeyButtonEvent(boolean isDown, int key) -> {
        out.writeByte(ClientEventType.KEY_EVENT);
        out.writeBoolean(isDown);
        out.writeZero(2);
        out.writeInt(key);
      }
      case QemuExtendedKeyEvent(boolean down, int keysym, int keycode) -> {
        out.writeByte(ClientEventType.AL);
        out.writeByte(QemuExtendedKeyEvent.SUBMESSAGE_EXTENDED_KEY);
        out.writeShort(down ? 1 : 0);
        out.writeInt(keysym);
        out.writeInt(keycode);
      }
      case PointerEvent(byte buttonMask, int xPos, int yPos) -> {
        out.writeByte(ClientEventType.POINTER_EVENT);
        out.writeByte(buttonMask);
        out.writeShort(xPos);
        out.writeShort(yPos);
      }
      case ClientCutText(String text) -> {
        byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
        out.writeByte(ClientEventType.CLIENT_CUT_TEXT);
        out.writeZero(3);
        out.writeInt(bytes.length);
        out.writeBytes(bytes);
      }
      case ExtendedClientCutText(String text) -> ExtendedClipboard.writeProvideText(out, text);
      case SetDesktopSizeEvent(int width, int height, int screenId, int flags) -> {
        out.writeByte(ClientEventType.PO_SET_DESKTOP_SIZE);
        out.writeZero(1);
        out.writeShort(width);
        out.writeShort(height);
        out.writeByte(1);
        out.writeZero(1);
        out.writeInt(screenId);
        out.writeShort(0);
        out.writeShort(0);
        out.writeShort(width);
        out.writeShort(height);
        out.writeInt(flags);
      }
      case EnableContinuousUpdatesEvent(boolean enable, int x, int y, int width, int height) -> {
        out.writeByte(ClientEventType.ENABLE_CONTINUOUS_UPDATES);
        out.writeBoolean(enable);
        out.writeShort(x);
        out.writeShort(y);
        out.writeShort(width);
        out.writeShort(height);
      }
      case FenceEvent(int flags, byte[] payload) -> {
        out.writeByte(ClientEventType.FENCE);
        out.writeZero(3);
        out.writeInt(flags);
        int len = Math.min(payload.length, 64);
        out.writeByte(len);
        if (len > 0) {
          out.writeBytes(payload, 0, len);
        }
      }
      case XvpClientEvent(int version, int code) -> {
        out.writeByte(ClientEventType.CD_XVP);
        out.writeZero(1);
        out.writeByte(version);
        out.writeByte(code);
      }
    }
  }
}
