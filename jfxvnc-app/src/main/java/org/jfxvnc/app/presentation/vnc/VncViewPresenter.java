package org.jfxvnc.app.presentation.vnc;

import java.net.URL;
import java.util.ResourceBundle;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.ScrollPane;
import javafx.scene.effect.BoxBlur;
import javafx.scene.effect.Effect;
import org.jfxvnc.app.persist.SessionContext;
import org.jfxvnc.ui.control.VncImageView;
import org.jfxvnc.ui.service.VncRenderService;

public class VncViewPresenter implements Initializable {

  private final SessionContext ctx;
  private final VncRenderService con;

  public VncViewPresenter(SessionContext ctx, VncRenderService con) {
    this.ctx = ctx;
    this.con = con;
  }

  @FXML private ScrollPane scrollPane;

  private final Effect blurEffect = new BoxBlur();

  private VncImageView vncView;

  @Override
  public void initialize(URL location, ResourceBundle resources) {

    vncView = new VncImageView();
    scrollPane.setContent(vncView);
    con.setEventConsumer(vncView);
    con.serverCutTextProperty().addListener((l, old, text) -> vncView.addClipboardText(text));

    con.onlineProperty()
        .addListener((l, old, online) ->
            Platform.runLater(() -> {
              vncView.setDisable(!online);
              vncView.setEffect(online ? null : blurEffect);
            }));

    con.inputEventListenerProperty()
        .addListener(
            l -> vncView.registerInputEventListener(con.inputEventListenerProperty().get()));
    con.getConfiguration()
        .clientCursorProperty()
        .addListener((l, a, b) -> vncView.setUseClientCursor(b));

    vncView.setOnZoom(e -> con.zoomLevelProperty().set(e.getTotalZoomFactor()));

    con.zoomLevelProperty()
        .addListener((l, old, zoom) -> vncView.zoomLevelProperty().set(zoom.doubleValue()));
  }
}
