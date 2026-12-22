package org.jfxvnc.ui;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.util.Duration;
import org.jfxvnc.net.rfb.codec.encoder.ClientCutText;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.encoder.KeyButtonMap;

public class CutTextEventHandler implements KeyButtonMap {

  private InputEventListener listener;

  private Timeline clipTask;
  private Clipboard clipboard;

  private final StringProperty clipTextProperty = new SimpleStringProperty();
  private final BooleanProperty enabled = new SimpleBooleanProperty(false);

  public CutTextEventHandler() {
    runOnFxThread(() -> {
      clipboard = Clipboard.getSystemClipboard();
      clipTask =
          new Timeline(
              new KeyFrame(
                  Duration.millis(500),
                  event -> {
                    if (clipboard.hasString()) {
                      String newString = clipboard.getString();
                      if (newString == null) {
                        return;
                      }
                      if (clipTextProperty.get() == null) {
                        clipTextProperty.set(newString);
                        return;
                      }
                      if (!clipTextProperty.get().equals(newString)) {
                        fire(new ClientCutText(newString.replace("\r\n", "\n")));
                        clipTextProperty.set(newString);
                      }
                    }
                  }));
      clipTask.setCycleCount(Animation.INDEFINITE);
    });

    enabled.addListener((l, o, n) ->
        runOnFxThread(() -> {
          if (clipTask == null) {
            return;
          }
          if (n) {
            clipTask.play();
          } else {
            clipTask.stop();
            clipTextProperty.set(null);
          }
        }));
  }

  public void stop() {
    enabled.unbind();
    enabled.set(false);
    listener = null;
    runOnFxThread(() -> {
      if (clipTask != null) {
        clipTask.stop();
      }
      clipTextProperty.set(null);
    });
  }

  private static void runOnFxThread(Runnable task) {
    try {
      Platform.runLater(task);
    } catch (IllegalStateException ignored) {
      // JavaFX toolkit not initialized (e.g. headless unit test)
    }
  }

  public void setInputEventListener(InputEventListener listener) {
    this.listener = listener;
  }

  public void addClipboardText(String text) {
    Platform.runLater(() -> {
      ClipboardContent content = new ClipboardContent();
      content.putString(text);
      clipboard.setContent(content);
    });
  }

  public BooleanProperty enabledProperty() {
    return enabled;
  }

  private void fire(ClientCutText msg) {
    if (listener != null) {
      listener.sendInputEvent(msg);
    }
  }
}
