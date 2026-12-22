package org.jfxvnc.swing.control;

import io.netty.buffer.ByteBuf;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.awt.image.VolatileImage;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import org.jfxvnc.net.rfb.codec.decoder.BellEvent;
import org.jfxvnc.net.rfb.codec.decoder.ColourMapEvent;
import org.jfxvnc.net.rfb.codec.decoder.ServerCutTextEvent;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.encoder.PointerEvent;
import org.jfxvnc.net.rfb.render.ConnectInfoEvent;
import org.jfxvnc.net.rfb.render.rect.CopyImageRect;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.jfxvnc.net.rfb.render.rect.HextileImageRect;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.jfxvnc.net.rfb.render.rect.ZlibImageRect;
import org.jfxvnc.swing.SwingCutTextEventHandler;
import org.jfxvnc.swing.SwingKeyButtonEventHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * High-performance embeddable Java Swing VNC viewport component.
 *
 * <p>Backed by a {@link VncFramebuffer} ({@code DataBufferInt}) with coalesced dirty-region
 * tracking, incremental hardware-accelerated {@link VolatileImage} uploads, aspect-ratio-preserving
 * scaling and zoom, remote cursor rendering, keyboard/mouse/wheel input, and clipboard
 * synchronization.
 */
public class VncPanel extends JPanel
    implements Scrollable, BiConsumer<ServerDecoderEvent, ImageRect> {

  private static final Logger logger = LoggerFactory.getLogger(VncPanel.class);
  private static final long serialVersionUID = 1L;

  private final AtomicBoolean repaintScheduled = new AtomicBoolean(false);
  private volatile VncFramebuffer framebuffer;
  private volatile int[] colorMap;

  private volatile boolean scaleToFit = true;
  private volatile double zoomFactor = 1.0;
  private int remoteWidth = 1024;
  private int remoteHeight = 768;

  private transient VolatileImage vramCache;
  private int vramWidth;
  private int vramHeight;
  private boolean fullCacheRefreshNeeded = true;
  private boolean volatileDisabled;

  private volatile InputEventListener inputListener;
  private final SwingKeyButtonEventHandler keyHandler = new SwingKeyButtonEventHandler();
  private final SwingCutTextEventHandler cutTextHandler = new SwingCutTextEventHandler();
  private int buttonMask;

  private volatile boolean useClientCursor;
  private volatile boolean hideLocalCursor;
  private Cursor invisibleCursor;
  private transient volatile BufferedImage remoteCursorImage;
  private volatile int remoteCursorHotX;
  private volatile int remoteCursorHotY;
  private volatile int mouseRemoteX = -1;
  private volatile int mouseRemoteY = -1;
  private volatile boolean mouseInsidePanel;

  @SuppressWarnings("this-escape")
  public VncPanel() {
    setBackground(new Color(0x101820));
    setFocusable(true);
    setFocusTraversalKeysEnabled(false);
    setOpaque(true);
    installMouseHandlers();
    keyHandler.register(this);
  }

  public void registerInputEventListener(InputEventListener listener) {
    Objects.requireNonNull(listener, "input listener must not be null");
    this.inputListener = listener;
    keyHandler.setInputEventListener(listener);
    cutTextHandler.setInputEventListener(listener);
  }

  public void unregisterInputEventListener() {
    this.inputListener = null;
    keyHandler.setInputEventListener(null);
    cutTextHandler.setInputEventListener(null);
  }

  public void sendCtrlAltDelete() {
    keyHandler.sendCtrlAltDelete();
  }

  public boolean isScaleToFit() {
    return scaleToFit;
  }

  public void setScaleToFit(boolean scaleToFit) {
    this.scaleToFit = scaleToFit;
    revalidate();
    repaint();
  }

  public double getZoomFactor() {
    return zoomFactor;
  }

  public void setZoomFactor(double zoomFactor) {
    this.zoomFactor = Math.max(0.25, Math.min(4.0, zoomFactor));
    this.scaleToFit = false;
    revalidate();
    repaint();
  }

  public void zoomIn() {
    setZoomFactor(getEffectiveScale() * 1.25);
  }

  public void zoomOut() {
    setZoomFactor(getEffectiveScale() / 1.25);
  }

  public void resetZoom() {
    setZoomFactor(1.0);
  }

  public double getEffectiveScale() {
    if (!scaleToFit) {
      return zoomFactor;
    }
    if (getWidth() <= 0 || getHeight() <= 0 || remoteWidth <= 0 || remoteHeight <= 0) {
      return 1.0;
    }
    return Math.min((double) getWidth() / remoteWidth, (double) getHeight() / remoteHeight);
  }

  public boolean isUseClientCursor() {
    return useClientCursor;
  }

  public void setUseClientCursor(boolean useClientCursor) {
    this.useClientCursor = useClientCursor;
    if (!useClientCursor) {
      remoteCursorImage = null;
      SwingUtilities.invokeLater(() -> setCursor(Cursor.getDefaultCursor()));
    }
  }

  public boolean isHideLocalCursor() {
    return hideLocalCursor;
  }

  public void setHideLocalCursor(boolean hideLocalCursor) {
    this.hideLocalCursor = hideLocalCursor;
    SwingUtilities.invokeLater(this::updateLocalCursor);
  }

  @Override
  public void setEnabled(boolean enabled) {
    super.setEnabled(enabled);
    keyHandler.setEnabled(enabled);
    cutTextHandler.setEnabled(enabled);
  }

  @Override
  public void removeNotify() {
    super.removeNotify();
    releaseRenderResources();
  }

  public void releaseRenderResources() {
    Runnable flushTask =
        () -> {
          if (vramCache != null) {
            vramCache.flush();
            vramCache = null;
            vramWidth = 0;
            vramHeight = 0;
          }
          fullCacheRefreshNeeded = true;
        };
    if (SwingUtilities.isEventDispatchThread()) {
      flushTask.run();
    } else {
      SwingUtilities.invokeLater(flushTask);
    }
  }

  @Override
  public void accept(ServerDecoderEvent event, ImageRect rect) {
    if (event != null) {
      switch (event) {
        case ConnectInfoEvent info -> handleConnectInfo(info);
        case ColourMapEvent cmap -> handleColourMap(cmap);
        case ServerCutTextEvent(String text) -> cutTextHandler.setRemoteClipboardText(text);
        case BellEvent ignored -> {}
        default -> {}
      }
    }
    if (rect != null) {
      renderRect(rect);
    }
  }

  private void handleConnectInfo(ConnectInfoEvent info) {
    remoteWidth = info.frameWidth();
    remoteHeight = info.frameHeight();
    colorMap = null;
    if (framebuffer == null) {
      framebuffer = new VncFramebuffer(remoteWidth, remoteHeight);
    } else {
      framebuffer.resize(remoteWidth, remoteHeight);
    }
    fullCacheRefreshNeeded = true;
    SwingUtilities.invokeLater(() -> {
      revalidate();
      repaint();
    });
  }

  private void handleColourMap(ColourMapEvent event) {
    int[] colors = new int[event.numberOfColor()];
    for (int i = event.firstColor(); i < colors.length; i++) {
      int r = event.colors().readUnsignedShort();
      int g = event.colors().readUnsignedShort();
      int b = event.colors().readUnsignedShort();
      colors[i] = 0xFF000000 | ((r >> 8) << 16) | ((g >> 8) << 8) | (b >> 8);
    }
    this.colorMap = colors;
  }

  private void renderRect(ImageRect rect) {
    try {
      VncFramebuffer fb = this.framebuffer;
      if (fb == null) {
        logger.error("framebuffer has not been initialized");
        return;
      }
      switch (rect) {
        case HextileImageRect hextile -> {
          for (RawImageRect tile : hextile.rects()) {
            blitPixels(
                fb,
                tile.x(),
                tile.y(),
                tile.width(),
                tile.height(),
                tile.pixels(),
                tile.scanlineStride());
          }
          scheduleRepaint();
        }
        case RawImageRect raw -> {
          blitPixels(
              fb, raw.x(), raw.y(), raw.width(), raw.height(), raw.pixels(), raw.scanlineStride());
          scheduleRepaint();
        }
        case ZlibImageRect zlib -> {
          blitPixels(
              fb,
              zlib.x(),
              zlib.y(),
              zlib.width(),
              zlib.height(),
              zlib.pixels(),
              zlib.scanlineStride());
          scheduleRepaint();
        }
        case CopyImageRect copy -> {
          fb.copyRect(copy.srcX(), copy.srcY(), copy.x(), copy.y(), copy.width(), copy.height());
          scheduleRepaint();
        }
        case DesktopSizeRect desktop -> {
          remoteWidth = desktop.width();
          remoteHeight = desktop.height();
          fb.resize(remoteWidth, remoteHeight);
          fullCacheRefreshNeeded = true;
          SwingUtilities.invokeLater(() -> {
            revalidate();
            repaint();
          });
        }
        case CursorImageRect cursor -> handleCursorRect(cursor);
      }
    } catch (Exception e) {
      logger.error("Failed to render rect: " + rect, e);
    } finally {
      rect.release();
    }
  }

  private void blitPixels(
      VncFramebuffer fb, int x, int y, int width, int height, ByteBuf pixels, int scanlineStride) {
    int[] cmap = this.colorMap;
    if (cmap != null && scanlineStride == width) {
      fb.blitIndexed8(x, y, width, height, pixels, cmap);
    } else {
      fb.blitRgb24(x, y, width, height, pixels);
    }
  }

  private void handleCursorRect(CursorImageRect cRect) {
    if (!useClientCursor) {
      return;
    }
    int w = cRect.width();
    int h = cRect.height();
    if (w < 2 && h < 2) {
      remoteCursorImage = null;
      SwingUtilities.invokeLater(this::updateLocalCursor);
      return;
    }
    BufferedImage cImg = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    ByteBuf buf = cRect.pixels();
    int base = buf.readerIndex();
    boolean hasVisiblePixel = false;
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        int argb = buf.getInt(base + ((y * w + x) << 2));
        if ((argb >>> 24) != 0) {
          hasVisiblePixel = true;
        }
        cImg.setRGB(x, y, argb);
      }
    }
    if (!hasVisiblePixel) {
      remoteCursorImage = null;
      SwingUtilities.invokeLater(this::updateLocalCursor);
      return;
    }
    remoteCursorImage = cImg;
    remoteCursorHotX = cRect.hotspotX();
    remoteCursorHotY = cRect.hotspotY();
    SwingUtilities.invokeLater(this::updateLocalCursor);
  }

  private void scheduleRepaint() {
    if (repaintScheduled.compareAndSet(false, true)) {
      SwingUtilities.invokeLater(() -> {
        repaintScheduled.set(false);
        repaint();
      });
    }
  }

  @Override
  public Dimension getPreferredSize() {
    if (scaleToFit) {
      return new Dimension(remoteWidth, remoteHeight);
    }
    int w = Math.max(1, (int) Math.round(remoteWidth * zoomFactor));
    int h = Math.max(1, (int) Math.round(remoteHeight * zoomFactor));
    return new Dimension(w, h);
  }

  @Override
  public Dimension getPreferredScrollableViewportSize() {
    return getPreferredSize();
  }

  @Override
  public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
    return 16;
  }

  @Override
  public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
    return 64;
  }

  @Override
  public boolean getScrollableTracksViewportWidth() {
    return scaleToFit || (getParent() != null && getParent().getWidth() > getPreferredSize().width);
  }

  @Override
  public boolean getScrollableTracksViewportHeight() {
    return scaleToFit
        || (getParent() != null && getParent().getHeight() > getPreferredSize().height);
  }

  public Point panelToRemote(int px, int py) {
    Rectangle target =
        computeTargetRect(
            getWidth(), getHeight(), remoteWidth, remoteHeight, scaleToFit, zoomFactor);
    if (target.width <= 0 || target.height <= 0) {
      return null;
    }
    if (px < target.x
        || py < target.y
        || px >= target.x + target.width
        || py >= target.y + target.height) {
      return null;
    }
    int rx = (int) (((long) (px - target.x) * remoteWidth) / target.width);
    int ry = (int) (((long) (py - target.y) * remoteHeight) / target.height);
    return new Point(
        Math.max(0, Math.min(remoteWidth - 1, rx)), Math.max(0, Math.min(remoteHeight - 1, ry)));
  }

  public static Rectangle computeTargetRect(
      int panelW, int panelH, int srcW, int srcH, boolean scaleToFit, double zoomFactor) {
    if (panelW <= 0 || panelH <= 0 || srcW <= 0 || srcH <= 0) {
      return new Rectangle(0, 0, 0, 0);
    }
    if (!scaleToFit) {
      double clamped = Math.max(0.25, Math.min(4.0, zoomFactor));
      int drawW = Math.max(1, (int) Math.round(srcW * clamped));
      int drawH = Math.max(1, (int) Math.round(srcH * clamped));
      return new Rectangle(
          Math.max(0, (panelW - drawW) / 2), Math.max(0, (panelH - drawH) / 2), drawW, drawH);
    }
    double scale = Math.min((double) panelW / srcW, (double) panelH / srcH);
    int drawW = Math.max(1, (int) Math.round(srcW * scale));
    int drawH = Math.max(1, (int) Math.round(srcH * scale));
    return new Rectangle((panelW - drawW) / 2, (panelH - drawH) / 2, drawW, drawH);
  }

  @Override
  protected void paintComponent(Graphics g) {
    super.paintComponent(g);
    VncFramebuffer fb = this.framebuffer;
    if (fb == null) {
      return;
    }
    Graphics2D g2 = (Graphics2D) g;
    BufferedImage backing;
    Rectangle dirty;
    int fbW;
    int fbH;
    synchronized (fb) {
      backing = fb.image();
      fbW = fb.width();
      fbH = fb.height();
      dirty = fb.consumeDirtyRegion();
    }

    if (!volatileDisabled) {
      ensureVolatileCache(fbW, fbH);
    }
    if (vramCache != null) {
      GraphicsConfiguration gc = getGraphicsConfiguration();
      int validation = gc != null ? vramCache.validate(gc) : VolatileImage.IMAGE_OK;
      if (validation == VolatileImage.IMAGE_INCOMPATIBLE) {
        vramCache.flush();
        vramCache = null;
        ensureVolatileCache(fbW, fbH);
        fullCacheRefreshNeeded = true;
      } else if (validation == VolatileImage.IMAGE_RESTORED) {
        fullCacheRefreshNeeded = true;
      }

      if (vramCache != null) {
        if (fullCacheRefreshNeeded) {
          dirty = new Rectangle(0, 0, fbW, fbH);
          fullCacheRefreshNeeded = false;
        }
        if (dirty != null && dirty.width > 0 && dirty.height > 0) {
          Graphics2D vg = vramCache.createGraphics();
          try {
            int x2 = Math.min(fbW, dirty.x + dirty.width);
            int y2 = Math.min(fbH, dirty.y + dirty.height);
            vg.drawImage(backing, dirty.x, dirty.y, x2, y2, dirty.x, dirty.y, x2, y2, null);
          } finally {
            vg.dispose();
          }
        }
        drawImageToPanel(g2, vramCache, fbW, fbH);
        if (!vramCache.contentsLost()) {
          return;
        }
      }
    }

    drawImageToPanel(g2, backing, fbW, fbH);
  }

  private void drawImageToPanel(Graphics2D g2, java.awt.Image img, int fbW, int fbH) {
    Rectangle dst = computeTargetRect(getWidth(), getHeight(), fbW, fbH, scaleToFit, zoomFactor);
    if (dst.width != fbW || dst.height != fbH) {
      g2.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }
    g2.drawImage(img, dst.x, dst.y, dst.x + dst.width, dst.y + dst.height, 0, 0, fbW, fbH, null);

    BufferedImage cImg = remoteCursorImage;
    if (hideLocalCursor
        && useClientCursor
        && mouseInsidePanel
        && cImg != null
        && mouseRemoteX >= 0
        && mouseRemoteY >= 0) {
      double sx = (double) dst.width / fbW;
      double sy = (double) dst.height / fbH;
      int cx = dst.x + (int) Math.round((mouseRemoteX - remoteCursorHotX) * sx);
      int cy = dst.y + (int) Math.round((mouseRemoteY - remoteCursorHotY) * sy);
      int cw = Math.max(1, (int) Math.round(cImg.getWidth() * sx));
      int ch = Math.max(1, (int) Math.round(cImg.getHeight() * sy));
      g2.drawImage(cImg, cx, cy, cw, ch, null);
    }
  }

  private void ensureVolatileCache(int w, int h) {
    GraphicsConfiguration gc = getGraphicsConfiguration();
    if (gc == null || w <= 0 || h <= 0) {
      return;
    }
    if (vramCache == null || vramWidth != w || vramHeight != h) {
      if (vramCache != null) {
        vramCache.flush();
      }
      VolatileImage candidate = gc.createCompatibleVolatileImage(w, h);
      if (!candidate.getCapabilities().isAccelerated()) {
        candidate.flush();
        vramCache = null;
        vramWidth = 0;
        vramHeight = 0;
        volatileDisabled = true;
        return;
      }
      vramCache = candidate;
      vramWidth = w;
      vramHeight = h;
      fullCacheRefreshNeeded = true;
    }
  }

  private void installMouseHandlers() {
    MouseAdapter adapter =
        new MouseAdapter() {
          @Override
          public void mouseEntered(MouseEvent e) {
            mouseInsidePanel = true;
            updateLocalCursor();
            cutTextHandler.syncLocalClipboardToRemote();
          }

          @Override
          public void mouseExited(MouseEvent e) {
            mouseInsidePanel = false;
            if (hideLocalCursor && useClientCursor) {
              repaint();
            }
          }

          @Override
          public void mousePressed(MouseEvent e) {
            if (!isEnabled()) {
              return;
            }
            requestFocusInWindow();
            buttonMask |= toRfbButtonBit(e.getButton());
            sendPointer(e);
          }

          @Override
          public void mouseReleased(MouseEvent e) {
            if (!isEnabled()) {
              return;
            }
            buttonMask &= ~toRfbButtonBit(e.getButton());
            sendPointer(e);
          }

          @Override
          public void mouseMoved(MouseEvent e) {
            if (isEnabled()) {
              sendPointer(e);
            }
          }

          @Override
          public void mouseDragged(MouseEvent e) {
            if (isEnabled()) {
              sendPointer(e);
            }
          }

          @Override
          public void mouseWheelMoved(MouseWheelEvent e) {
            if (!isEnabled()) {
              return;
            }
            InputEventListener l = inputListener;
            Point pt = panelToRemote(e.getX(), e.getY());
            if (l == null || pt == null || e.getWheelRotation() == 0) {
              return;
            }
            byte scrollBit = e.getWheelRotation() > 0 ? (byte) 16 : (byte) 8;
            l.sendInputEvent(new PointerEvent((byte) (buttonMask | scrollBit), pt.x, pt.y));
            l.sendInputEvent(new PointerEvent((byte) buttonMask, pt.x, pt.y));
          }
        };
    addMouseListener(adapter);
    addMouseMotionListener(adapter);
    addMouseWheelListener(adapter);
  }

  private void sendPointer(MouseEvent e) {
    Point pt = panelToRemote(e.getX(), e.getY());
    if (pt == null) {
      return;
    }
    mouseRemoteX = pt.x;
    mouseRemoteY = pt.y;
    InputEventListener l = inputListener;
    if (l != null) {
      l.sendInputEvent(new PointerEvent((byte) buttonMask, pt.x, pt.y));
    }
    if (hideLocalCursor && useClientCursor) {
      scheduleRepaint();
    }
  }

  private static int toRfbButtonBit(int awtButton) {
    return switch (awtButton) {
      case MouseEvent.BUTTON1 -> 1;
      case MouseEvent.BUTTON2 -> 2;
      case MouseEvent.BUTTON3 -> 4;
      default -> 0;
    };
  }

  private Cursor getInvisibleCursor() {
    if (invisibleCursor == null) {
      Toolkit toolkit = Toolkit.getDefaultToolkit();
      Dimension best = toolkit.getBestCursorSize(1, 1);
      int w = Math.max(1, best.width);
      int h = Math.max(1, best.height);
      BufferedImage blank = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      invisibleCursor = toolkit.createCustomCursor(blank, new Point(0, 0), "vnc-hidden");
    }
    return invisibleCursor;
  }

  private void updateLocalCursor() {
    if (hideLocalCursor) {
      setCursor(getInvisibleCursor());
      repaint();
      return;
    }
    BufferedImage cImg = remoteCursorImage;
    if (useClientCursor && cImg != null) {
      Toolkit toolkit = Toolkit.getDefaultToolkit();
      Dimension best = toolkit.getBestCursorSize(cImg.getWidth(), cImg.getHeight());
      PreparedCursor prepared = prepareCursorImage(cImg, remoteCursorHotX, remoteCursorHotY, best);
      setCursor(toolkit.createCustomCursor(prepared.image(), prepared.hotspot(), "vnc-cursor"));
    } else {
      setCursor(Cursor.getDefaultCursor());
    }
  }

  public record PreparedCursor(BufferedImage image, Point hotspot) {}

  /**
   * Pads smaller cursor images into the OS-required {@code bestSize} without stretching (preventing
   * oversized cursors on Windows where AWT stretches smaller images to 32x32), and scales down
   * proportionally only if the remote cursor exceeds {@code bestSize}.
   */
  public static PreparedCursor prepareCursorImage(
      BufferedImage src, int hotX, int hotY, Dimension bestSize) {
    int srcW = src.getWidth();
    int srcH = src.getHeight();
    int targetW = (bestSize != null && bestSize.width > 0) ? bestSize.width : srcW;
    int targetH = (bestSize != null && bestSize.height > 0) ? bestSize.height : srcH;

    if (srcW == targetW && srcH == targetH) {
      int cx = Math.max(0, Math.min(hotX, targetW - 1));
      int cy = Math.max(0, Math.min(hotY, targetH - 1));
      return new PreparedCursor(src, new Point(cx, cy));
    }

    BufferedImage padded = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = padded.createGraphics();
    try {
      if (srcW <= targetW && srcH <= targetH) {
        // Draw at 1:1 native pixel size in top-left corner so OS does not stretch it
        g.drawImage(src, 0, 0, null);
        int cx = Math.max(0, Math.min(hotX, targetW - 1));
        int cy = Math.max(0, Math.min(hotY, targetH - 1));
        return new PreparedCursor(padded, new Point(cx, cy));
      } else {
        // Remote cursor exceeds OS max cursor size: scale down proportionally
        double scale = Math.min((double) targetW / srcW, (double) targetH / srcH);
        int drawW = Math.max(1, (int) Math.round(srcW * scale));
        int drawH = Math.max(1, (int) Math.round(srcH * scale));
        g.setRenderingHint(
            RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, drawW, drawH, null);
        int cx = Math.max(0, Math.min((int) Math.round(hotX * scale), targetW - 1));
        int cy = Math.max(0, Math.min((int) Math.round(hotY * scale), targetH - 1));
        return new PreparedCursor(padded, new Point(cx, cy));
      }
    } finally {
      g.dispose();
    }
  }
}
