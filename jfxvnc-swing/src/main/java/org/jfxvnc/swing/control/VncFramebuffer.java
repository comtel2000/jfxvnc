package org.jfxvnc.swing.control;

import io.netty.buffer.ByteBuf;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

/**
 * High-performance 32-bit integer framebuffer ({@link BufferedImage#TYPE_INT_RGB}) with coalesced
 * dirty-region tracking for incremental upload to a hardware-accelerated {@code VolatileImage}.
 */
public final class VncFramebuffer {

  private int width;
  private int height;
  private BufferedImage image;
  private int[] pixels;

  private final Object dirtyLock = new Object();
  private boolean dirty;
  private int dirtyMinX;
  private int dirtyMinY;
  private int dirtyMaxX;
  private int dirtyMaxY;

  public VncFramebuffer(int width, int height) {
    resize(width, height);
  }

  public synchronized void resize(int newWidth, int newHeight) {
    if (newWidth <= 0 || newHeight <= 0) {
      throw new IllegalArgumentException(
          "Invalid framebuffer dimensions: " + newWidth + "x" + newHeight);
    }
    if (this.width == newWidth && this.height == newHeight && this.image != null) {
      return;
    }
    if (this.image != null) {
      this.image.flush();
    }
    this.width = newWidth;
    this.height = newHeight;
    this.image = new BufferedImage(newWidth, newHeight, BufferedImage.TYPE_INT_RGB);
    this.image.setAccelerationPriority(1.0f);
    this.pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
    Arrays.fill(this.pixels, 0xFF101820);
    markDirty(0, 0, newWidth, newHeight);
  }

  public synchronized int width() {
    return width;
  }

  public synchronized int height() {
    return height;
  }

  public synchronized BufferedImage image() {
    return image;
  }

  public synchronized int[] pixels() {
    return pixels;
  }

  /**
   * Blits packed 24-bit RGB pixels from a Netty {@link ByteBuf} directly into the integer
   * framebuffer.
   */
  public synchronized void blitRgb24(int dstX, int dstY, int w, int h, ByteBuf rgb) {
    if (w <= 0 || h <= 0 || pixels == null) {
      return;
    }
    int x0 = Math.max(0, dstX);
    int y0 = Math.max(0, dstY);
    int x1 = Math.min(width, dstX + w);
    int y1 = Math.min(height, dstY + h);
    if (x0 >= x1 || y0 >= y1) {
      return;
    }
    int srcBase = rgb.readerIndex();
    int srcStride = w * 3;
    if (rgb.hasArray()) {
      byte[] arr = rgb.array();
      int arrayBase = rgb.arrayOffset() + srcBase;
      for (int y = y0; y < y1; y++) {
        int srcRow = arrayBase + ((y - dstY) * srcStride) + ((x0 - dstX) * 3);
        int dstRow = y * width + x0;
        for (int x = x0; x < x1; x++) {
          int r = arr[srcRow] & 0xFF;
          int g = arr[srcRow + 1] & 0xFF;
          int b = arr[srcRow + 2] & 0xFF;
          pixels[dstRow++] = 0xFF000000 | (r << 16) | (g << 8) | b;
          srcRow += 3;
        }
      }
    } else {
      for (int y = y0; y < y1; y++) {
        int srcRow = srcBase + ((y - dstY) * srcStride) + ((x0 - dstX) * 3);
        int dstRow = y * width + x0;
        for (int x = x0; x < x1; x++) {
          pixels[dstRow++] = 0xFF000000 | rgb.getUnsignedMedium(srcRow);
          srcRow += 3;
        }
      }
    }
    markDirty(x0, y0, x1 - x0, y1 - y0);
  }

  /** Blits 8-bit indexed pixels from a Netty {@link ByteBuf} using the supplied ARGB color map. */
  public synchronized void blitIndexed8(
      int dstX, int dstY, int w, int h, ByteBuf indices, int[] colorMap) {
    if (w <= 0 || h <= 0 || pixels == null || colorMap == null) {
      return;
    }
    int x0 = Math.max(0, dstX);
    int y0 = Math.max(0, dstY);
    int x1 = Math.min(width, dstX + w);
    int y1 = Math.min(height, dstY + h);
    if (x0 >= x1 || y0 >= y1) {
      return;
    }
    int srcBase = indices.readerIndex();
    for (int y = y0; y < y1; y++) {
      int srcRow = srcBase + ((y - dstY) * w) + (x0 - dstX);
      int dstRow = y * width + x0;
      for (int x = x0; x < x1; x++) {
        int idx = indices.getUnsignedByte(srcRow++);
        pixels[dstRow++] = idx < colorMap.length ? colorMap[idx] : 0xFF000000;
      }
    }
    markDirty(x0, y0, x1 - x0, y1 - y0);
  }

  /** Screen-to-screen rectangle copy (handles overlapping regions safely). */
  public synchronized void copyRect(int srcX, int srcY, int dstX, int dstY, int w, int h) {
    if (w <= 0 || h <= 0 || pixels == null) {
      return;
    }
    int clipLeft = Math.max(0, Math.max(-srcX, -dstX));
    int clipTop = Math.max(0, Math.max(-srcY, -dstY));
    int clipRight = Math.min(w, Math.min(width - srcX, width - dstX));
    int clipBottom = Math.min(h, Math.min(height - srcY, height - dstY));
    int copyW = clipRight - clipLeft;
    int copyH = clipBottom - clipTop;
    if (copyW <= 0 || copyH <= 0) {
      return;
    }
    int sx = srcX + clipLeft;
    int sy = srcY + clipTop;
    int dx = dstX + clipLeft;
    int dy = dstY + clipTop;

    if (dy > sy) {
      for (int row = copyH - 1; row >= 0; row--) {
        System.arraycopy(pixels, (sy + row) * width + sx, pixels, (dy + row) * width + dx, copyW);
      }
    } else {
      for (int row = 0; row < copyH; row++) {
        System.arraycopy(pixels, (sy + row) * width + sx, pixels, (dy + row) * width + dx, copyW);
      }
    }
    markDirty(dx, dy, copyW, copyH);
  }

  public void markDirty(int x, int y, int w, int h) {
    if (w <= 0 || h <= 0) {
      return;
    }
    int x0 = Math.max(0, x);
    int y0 = Math.max(0, y);
    int x1 = Math.min(width, x + w);
    int y1 = Math.min(height, y + h);
    if (x0 >= x1 || y0 >= y1) {
      return;
    }
    synchronized (dirtyLock) {
      if (!dirty) {
        dirty = true;
        dirtyMinX = x0;
        dirtyMinY = y0;
        dirtyMaxX = x1;
        dirtyMaxY = y1;
      } else {
        dirtyMinX = Math.min(dirtyMinX, x0);
        dirtyMinY = Math.min(dirtyMinY, y0);
        dirtyMaxX = Math.max(dirtyMaxX, x1);
        dirtyMaxY = Math.max(dirtyMaxY, y1);
      }
    }
  }

  public Rectangle consumeDirtyRegion() {
    synchronized (dirtyLock) {
      if (!dirty) {
        return null;
      }
      Rectangle rect =
          new Rectangle(dirtyMinX, dirtyMinY, dirtyMaxX - dirtyMinX, dirtyMaxY - dirtyMinY);
      dirty = false;
      return rect;
    }
  }

  public synchronized void flush() {
    if (image != null) {
      image.flush();
    }
  }
}
