package org.jfxvnc.swing;

import java.awt.HeadlessException;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.util.Objects;
import org.jfxvnc.net.rfb.codec.encoder.ClientCutText;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pure Java Swing clipboard bridge for synchronizing remote VNC cut text with the local system
 * clipboard.
 */
public class SwingCutTextEventHandler {

  private static final Logger logger = LoggerFactory.getLogger(SwingCutTextEventHandler.class);

  private volatile InputEventListener listener;
  private volatile boolean enabled = true;
  private volatile String lastClipText;

  public void setInputEventListener(InputEventListener listener) {
    this.listener = listener;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public boolean isEnabled() {
    return enabled;
  }

  /** Applies remote server cut text to the local AWT system clipboard. */
  public void setRemoteClipboardText(String text) {
    if (text == null || Objects.equals(lastClipText, text)) {
      return;
    }
    lastClipText = text;
    try {
      Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
      clipboard.setContents(new StringSelection(text), null);
    } catch (HeadlessException | IllegalStateException e) {
      logger.debug("Unable to update system clipboard: {}", e.getMessage());
    }
  }

  /** Reads the local AWT system clipboard and sends it to the remote VNC server if changed. */
  public void syncLocalClipboardToRemote() {
    if (!enabled) {
      return;
    }
    InputEventListener l = listener;
    if (l == null) {
      return;
    }
    try {
      Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
      if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
        String text = (String) clipboard.getData(DataFlavor.stringFlavor);
        if (text != null && !text.equals(lastClipText)) {
          lastClipText = text;
          l.sendInputEvent(new ClientCutText(text));
        }
      }
    } catch (HeadlessException
        | IllegalStateException
        | UnsupportedFlavorException
        | IOException e) {
      logger.debug("Unable to read system clipboard: {}", e.getMessage());
    }
  }
}
