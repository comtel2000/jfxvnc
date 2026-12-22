package org.jfxvnc.ui.control;

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Dimension2D;
import javafx.scene.Cursor;
import javafx.scene.ImageCursor;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import org.jfxvnc.net.rfb.codec.decoder.BellEvent;
import org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent;
import org.jfxvnc.net.rfb.codec.decoder.ServerCutTextEvent;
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
import org.jfxvnc.ui.CutTextEventHandler;
import org.jfxvnc.ui.KeyButtonEventHandler;
import org.jfxvnc.ui.PointerEventHandler;
import org.slf4j.LoggerFactory;

public class VncImageView extends ImageView implements BiConsumer<ServerDecoderEvent, ImageRect> {

  private static final org.slf4j.Logger logger = LoggerFactory.getLogger(VncImageView.class);

  private WritableImage vncImage;
  private int[] copyBuffer;

  private PointerEventHandler pointerHandler;
  private CutTextEventHandler cutTextHandler;
  private KeyButtonEventHandler keyHandler;

  private ImageCursor remoteCursor;

  private boolean useClientCursor = false;

  private final PixelFormat<ByteBuffer> DEFAULT_PIXELFORMAT = PixelFormat.getByteRgbInstance();

  private AtomicReference<PixelFormat<ByteBuffer>> pixelFormat =
      new AtomicReference<>(DEFAULT_PIXELFORMAT);

  static final int MAX_PENDING_RECTS = 1024;
  static final int MAX_RECTS_PER_PULSE = 256;

  private final ConcurrentLinkedQueue<ImageRect> pendingRects = new ConcurrentLinkedQueue<>();
  private final AtomicInteger pendingCount = new AtomicInteger(0);
  private final AtomicBoolean drainScheduled = new AtomicBoolean(false);

  private SimpleDoubleProperty zoomLevel;

  public VncImageView() {
    setPreserveRatio(true);
    setFocusTraversable(true);
    registerListener();
  }

  public void registerListener() {

    setOnMouseEntered(event -> {
      if (!isDisabled()) {
        requestFocus();
        setCursor(remoteCursor != null ? remoteCursor : Cursor.DEFAULT);
      }
    });

    setOnMouseExited(event -> {
      if (!isDisabled()) {
        setCursor(Cursor.DEFAULT);
      }
    });

    zoomLevelProperty()
        .addListener(l -> {
          if (getImage() != null) {
            setFitHeight(getImage().getHeight() * zoomLevelProperty().get());
          }
        });
  }

  public void setPixelFormat(ColourMapEvent event) {
    int[] colors = new int[event.numberOfColor()];
    for (int i = event.firstColor(); i < colors.length; i++) {
      int r = event.colors().readUnsignedShort();
      int g = event.colors().readUnsignedShort();
      int b = event.colors().readUnsignedShort();
      colors[i] = (0xff << 24) | ((r >> 8) << 16) | ((g >> 8) << 8) | (b >> 8);
    }

    pixelFormat.set(PixelFormat.createByteIndexedInstance(colors));
  }

  @Override
  public void accept(ServerDecoderEvent event, ImageRect rect) {
    if (event != null) {
      switch (event) {
        case ConnectInfoEvent info -> Platform.runLater(() -> setConnectInfoEvent(info));
        case ColourMapEvent cmap -> Platform.runLater(() -> setPixelFormat(cmap));
        case BellEvent ignored -> {}
        case ServerCutTextEvent ignored -> {}
        default -> {}
      }
    }
    if (rect != null) {
      enqueueRect(rect);
    }
  }

  void enqueueRect(ImageRect rect) {
    if (rect instanceof DesktopSizeRect) {
      // A desktop resize supersedes all previously queued rects
      clearPendingRects();
    } else {
      while (pendingCount.get() >= MAX_PENDING_RECTS) {
        ImageRect dropped = pendingRects.poll();
        if (dropped == null) {
          break;
        }
        pendingCount.decrementAndGet();
        dropped.release();
      }
    }
    pendingRects.offer(rect);
    pendingCount.incrementAndGet();
    if (drainScheduled.compareAndSet(false, true)) {
      runOnFxThread(this::drainPendingRects);
    }
  }

  void drainPendingRects() {
    drainScheduled.set(false);
    int processed = 0;
    ImageRect rect;
    while (processed < MAX_RECTS_PER_PULSE && (rect = pendingRects.poll()) != null) {
      pendingCount.decrementAndGet();
      render(rect);
      processed++;
    }
    if (!pendingRects.isEmpty() && drainScheduled.compareAndSet(false, true)) {
      runOnFxThread(this::drainPendingRects);
    }
  }

  private void clearPendingRects() {
    ImageRect pending;
    while ((pending = pendingRects.poll()) != null) {
      pendingCount.decrementAndGet();
      pending.release();
    }
  }

  int pendingRectCount() {
    return pendingCount.get();
  }

  private static void runOnFxThread(Runnable task) {
    try {
      Platform.runLater(task);
    } catch (IllegalStateException ignored) {
      // JavaFX toolkit not initialized (e.g. headless unit test)
    }
  }

  private void render(ImageRect rect) {
    try {
      if (vncImage == null && !(rect instanceof DesktopSizeRect)) {
        logger.error("canvas image has not been initialized");
        return;
      }
      switch (rect) {
        case HextileImageRect hextileRect -> {
          for (RawImageRect rawRect : hextileRect.rects()) {
            vncImage
                .getPixelWriter()
                .setPixels(
                    rawRect.x(),
                    rawRect.y(),
                    rawRect.width(),
                    rawRect.height(),
                    pixelFormat.get(),
                    rawRect.pixels().nioBuffer(),
                    rawRect.scanlineStride());
          }
        }
        case RawImageRect rawRect ->
            vncImage
                .getPixelWriter()
                .setPixels(
                    rawRect.x(),
                    rawRect.y(),
                    rawRect.width(),
                    rawRect.height(),
                    pixelFormat.get(),
                    rawRect.pixels().nioBuffer(),
                    rawRect.scanlineStride());
        case ZlibImageRect zlibRect ->
            vncImage
                .getPixelWriter()
                .setPixels(
                    zlibRect.x(),
                    zlibRect.y(),
                    zlibRect.width(),
                    zlibRect.height(),
                    pixelFormat.get(),
                    zlibRect.pixels().nioBuffer(),
                    zlibRect.scanlineStride());
        case CopyImageRect copyImageRect -> {
          int w = copyImageRect.width();
          int h = copyImageRect.height();
          int required = w * h;
          if (copyBuffer == null || copyBuffer.length < required) {
            copyBuffer = new int[required];
          }
          PixelReader reader = vncImage.getPixelReader();
          reader.getPixels(
              copyImageRect.srcX(),
              copyImageRect.srcY(),
              w,
              h,
              PixelFormat.getIntArgbInstance(),
              copyBuffer,
              0,
              w);
          vncImage
              .getPixelWriter()
              .setPixels(
                  copyImageRect.x(),
                  copyImageRect.y(),
                  w,
                  h,
                  PixelFormat.getIntArgbInstance(),
                  copyBuffer,
                  0,
                  w);
        }
        case CursorImageRect cRect -> {
          if (!useClientCursor) {
            logger.warn("ignore cursor encoding");
            return;
          }
          if (cRect.height() < 2 && cRect.width() < 2) {
            remoteCursor = null;
            setCursor(Cursor.DEFAULT);
            return;
          }
          int pixelCount = cRect.width() * cRect.height();
          boolean hasVisiblePixel = false;
          int base = cRect.pixels().readerIndex();
          for (int i = 0; i < pixelCount; i++) {
            if ((cRect.pixels().getInt(base + (i << 2)) >>> 24) != 0) {
              hasVisiblePixel = true;
              break;
            }
          }
          if (!hasVisiblePixel) {
            remoteCursor = null;
            setCursor(Cursor.DEFAULT);
            return;
          }
          Dimension2D dim = ImageCursor.getBestSize(cRect.width(), cRect.height());
          int targetW = dim.getWidth() > 0 ? (int) dim.getWidth() : cRect.width();
          int targetH = dim.getHeight() > 0 ? (int) dim.getHeight() : cRect.height();
          WritableImage cImage = new WritableImage(targetW, targetH);
          cImage
              .getPixelWriter()
              .setPixels(
                  0,
                  0,
                  Math.min(targetW, cRect.width()),
                  Math.min(targetH, cRect.height()),
                  PixelFormat.getIntArgbInstance(),
                  cRect.pixels().nioBuffer().asIntBuffer(),
                  cRect.width());
          double hotX = Math.max(0, Math.min(cRect.hotspotX(), targetW - 1));
          double hotY = Math.max(0, Math.min(cRect.hotspotY(), targetH - 1));
          remoteCursor = new ImageCursor(cImage, hotX, hotY);
          setCursor(remoteCursor);
        }
        case DesktopSizeRect desktopRect -> {
          logger.debug("resize image: {}", desktopRect);
          vncImage = new WritableImage(desktopRect.width(), desktopRect.height());
          setImage(vncImage);
          setFitHeight(vncImage.getHeight() * zoomLevelProperty().get());
        }
      }
    } catch (Exception e) {
      logger.error("rect: " + rect, e);
    } finally {
      rect.release();
    }
  }

  public void registerInputEventListener(InputEventListener listener) {
    Objects.requireNonNull(listener, "input listener must not be null");
    if (pointerHandler == null) {

      pointerHandler = new PointerEventHandler();
      pointerHandler.register(this);
      pointerHandler.registerZoomLevel(zoomLevelProperty());
      pointerHandler.enabledProperty().bind(disabledProperty().not());
    }
    pointerHandler.setInputEventListener(listener);

    if (keyHandler == null) {
      keyHandler = new KeyButtonEventHandler();
      keyHandler.register(this);
      keyHandler.enabledProperty().bind(disabledProperty().not());
    }
    keyHandler.setInputEventListener(listener);

    if (cutTextHandler == null) {
      cutTextHandler = new CutTextEventHandler();
      cutTextHandler.enabledProperty().bind(disabledProperty().not());
    }
    cutTextHandler.setInputEventListener(listener);
  }

  public void unregisterInputEventListener() {
    if (pointerHandler != null) {
      pointerHandler.enabledProperty().unbind();
      pointerHandler.setInputEventListener(null);
      pointerHandler.unregister(this);
      pointerHandler = null;
    }

    if (keyHandler != null) {
      keyHandler.enabledProperty().unbind();
      keyHandler.setInputEventListener(null);
      keyHandler.unregister(this);
      keyHandler = null;
    }

    if (cutTextHandler != null) {
      cutTextHandler.stop();
      cutTextHandler = null;
    }
  }

  /**
   * Releases all input listeners, queued {@link ImageRect} buffers, remote cursor, and backing
   * framebuffer image. Call when closing or discarding this view to avoid memory/filter leaks.
   */
  public void destroy() {
    unregisterInputEventListener();
    clearPendingRects();
    remoteCursor = null;
    setCursor(Cursor.DEFAULT);
    vncImage = null;
    setImage(null);
    copyBuffer = null;
  }

  public DoubleProperty zoomLevelProperty() {
    if (zoomLevel == null) {
      zoomLevel = new SimpleDoubleProperty(1.0);
    }
    return zoomLevel;
  }

  public boolean isUseClientCursor() {
    return useClientCursor;
  }

  public void setUseClientCursor(boolean flag) {
    this.useClientCursor = flag;
    if (!useClientCursor) {
      setCursor(Cursor.DEFAULT);
    }
  }

  public boolean addClipboardText(String text) {
    if (cutTextHandler != null) {
      cutTextHandler.addClipboardText(text);
      return true;
    }
    return false;
  }

  public void setConnectInfoEvent(ConnectInfoEvent e) {
    setImage(vncImage = new WritableImage(e.frameWidth(), e.frameHeight()));
    setFitHeight(getImage().getHeight() * zoomLevelProperty().get());
    pixelFormat.set(DEFAULT_PIXELFORMAT);
  }
}
