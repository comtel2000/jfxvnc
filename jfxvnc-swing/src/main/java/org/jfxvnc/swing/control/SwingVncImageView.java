package org.jfxvnc.swing.control;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Transparency;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.IndexColorModel;
import java.util.Objects;
import java.util.function.BiConsumer;
import org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.render.ConnectInfoEvent;
import org.jfxvnc.net.rfb.render.rect.CopyImageRect;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.jfxvnc.net.rfb.render.rect.HextileImageRect;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.jfxvnc.net.rfb.render.rect.ZlibImageRect;
import org.jfxvnc.swing.PointerEventHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SwingVncImageView extends VncComponent
    implements BiConsumer<ServerDecoderEvent, ImageRect> {

  private static final Logger logger = LoggerFactory.getLogger(SwingVncImageView.class);

  private static final long serialVersionUID = 2L;

  private IndexColorModel colorModel;
  private PointerEventHandler pointerHandler;

  public SwingVncImageView() {
    this(true, true);
  }

  public SwingVncImageView(boolean useVolatile, boolean resizable) {
    super(useVolatile, resizable);
    addPropertyChangeListener(
        "enabled",
        evt -> {
          if (pointerHandler != null) {
            pointerHandler.setEnabled((Boolean) evt.getNewValue());
          }
        });
  }

  @Override
  public void accept(ServerDecoderEvent event, ImageRect rect) {
    if (event instanceof ConnectInfoEvent connectInfo) {
      setConnectInfoEvent(connectInfo);
    } else if (event instanceof ColourMapEvent colourMap) {
      setPixelFormat(colourMap);
    }
    if (rect != null) {
      render(rect);
    }
  }

  private void setPixelFormat(ColourMapEvent event) {
    int[] colors = new int[event.numberOfColor()];
    for (int i = event.firstColor(); i < colors.length; i++) {
      int r = event.colors().readUnsignedShort();
      int g = event.colors().readUnsignedShort();
      int b = event.colors().readUnsignedShort();
      colors[i] = (0xff << 24) | ((r >> 8) << 16) | ((g >> 8) << 8) | (b >> 8);
    }

    colorModel =
        new IndexColorModel(
            8,
            colors.length,
            colors,
            event.firstColor(),
            false,
            Transparency.OPAQUE,
            DataBuffer.TYPE_BYTE);
    currentImage = getBufferedImage(currentImage.getWidth(), currentImage.getHeight(), colorModel);
  }

  private void setConnectInfoEvent(ConnectInfoEvent e) {
    currentImage = getBufferedImage(e.frameWidth(), e.frameHeight(), BufferedImage.TYPE_3BYTE_BGR);
    setPreferredSize(new Dimension(e.frameWidth(), e.frameHeight()));
    if (!isResizable()) {
      setMinimumSize(getPreferredSize());
      setMaximumSize(getPreferredSize());
      setSize(getPreferredSize());
    }
  }

  private void render(ImageRect rect) {
    try {
      if (currentImage == null) {
        logger.error("canvas image has not been initialized");
        return;
      }
      switch (rect) {
        case HextileImageRect hextileRect -> {
          for (RawImageRect rawRect : hextileRect.rects()) {
            renderFrame(
                rawRect.x(), rawRect.y(), rawRect.width(), rawRect.height(), rawRect.pixels());
          }
        }
        case RawImageRect rawRect ->
            renderFrame(
                rawRect.x(), rawRect.y(), rawRect.width(), rawRect.height(), rawRect.pixels());
        case ZlibImageRect zlibRect ->
            renderFrame(
                zlibRect.x(), zlibRect.y(), zlibRect.width(), zlibRect.height(), zlibRect.pixels());
        case CopyImageRect copy -> {
          Graphics2D gc = (Graphics2D) currentImage.getGraphics();
          try {
            gc.copyArea(
                copy.srcX(),
                copy.srcY(),
                copy.width(),
                copy.height(),
                copy.x() - copy.srcX(),
                copy.y() - copy.srcY());
          } finally {
            gc.dispose();
          }
          update(copy.x(), copy.y(), copy.width(), copy.height());
        }
        case DesktopSizeRect desktopRect -> {
          logger.debug("resize image: {}", desktopRect);
          if (colorModel != null) {
            currentImage = getBufferedImage(desktopRect.width(), desktopRect.height(), colorModel);
          } else {
            currentImage =
                getBufferedImage(
                    desktopRect.width(), desktopRect.height(), BufferedImage.TYPE_3BYTE_BGR);
          }
          update(0, 0, desktopRect.width(), desktopRect.height());
        }
        case CursorImageRect ignored -> logger.debug("cursor rect ignored in SwingVncImageView");
      }
    } catch (Exception e) {
      logger.error("rect: " + rect, e);
    } finally {
      rect.release();
    }
  }

  public void setZoomLevel(double zoomLevel) {
    if (pointerHandler != null) {
      pointerHandler.setZoomLevel(zoomLevel);
    }
  }

  public void registerInputEventListener(InputEventListener listener) {
    Objects.requireNonNull(listener, "input listener must not be null");
    if (pointerHandler == null) {
      pointerHandler = new PointerEventHandler();
      pointerHandler.setEnabled(isEnabled());
      pointerHandler.register(this);
    }
    pointerHandler.setInputEventListener(listener);
  }

  public void unregisterInputEventListener() {
    if (pointerHandler != null) {
      pointerHandler.unregister(this);
      pointerHandler = null;
    }
  }
}
