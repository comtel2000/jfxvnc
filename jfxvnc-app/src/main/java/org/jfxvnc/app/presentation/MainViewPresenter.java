package org.jfxvnc.app.presentation;

import java.awt.Toolkit;
import java.net.URL;
import java.text.MessageFormat;
import java.util.ResourceBundle;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.css.PseudoClass;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Slider;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.util.Duration;
import org.jfxvnc.app.AppContext;
import org.jfxvnc.app.persist.SessionContext;
import org.jfxvnc.app.presentation.detail.DetailView;
import org.jfxvnc.app.presentation.vnc.VncView;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.ConnectionException;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.VncException;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.ui.service.VncRenderService;

public class MainViewPresenter implements Initializable {

  private final AppContext appContext;
  private final SessionContext ctx;
  private final VncRenderService service;

  public MainViewPresenter(AppContext appContext) {
    this.appContext = appContext;
    this.ctx = appContext.getSessionContext();
    this.service = appContext.getVncService();
  }

  @FXML BorderPane mainPane;

  @FXML private Label statusLabel;

  @FXML private ProgressIndicator progress;

  @FXML private Button connectBtn;

  @FXML private Button disconnectBtn;

  @FXML private ToggleButton gearBtn;

  @FXML private Slider zoomSlider;

  @FXML private ToggleButton fullScreenBtn;

  @FXML private SplitPane splitPane;

  private volatile long lastPing = 0;
  private boolean errorDialogShowing;
  private Throwable lastShownError;

  private static final PseudoClass CONNECT_CLASS = PseudoClass.getPseudoClass("connect");
  private static final PseudoClass ONLINE_CLASS = PseudoClass.getPseudoClass("online");

  private static final PseudoClass WINDOW_CLASS = PseudoClass.getPseudoClass("window");

  private final StringProperty statusProperty = new SimpleStringProperty("-", "mainview.status");

  @Override
  public void initialize(URL location, ResourceBundle rb) {

    ctx.addBinding(statusProperty);

    VncView vncView = new VncView(appContext);
    DetailView detailView = new DetailView(appContext);

    splitPane.getItems().addAll(vncView.getView(), detailView.getView());
    splitPane.getDividers().get(0).setPosition(1.0);

    statusLabel.textProperty().bind(statusProperty);

    gearBtn
        .selectedProperty()
        .addListener(l -> {
          SplitPane.Divider divider = splitPane.getDividers().get(0);
          KeyValue value =
              new KeyValue(divider.positionProperty(), gearBtn.isSelected() ? 0.80 : 1.0);
          new Timeline(new KeyFrame(Duration.seconds(0.2), value)).play();
        });
    gearBtn.setSelected(true);

    connectBtn
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () ->
                    service.listeningModeProperty().get()
                        ? rb.getString("button.listening")
                        : rb.getString("button.connect"),
                service.listeningModeProperty()));

    disconnectBtn
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () ->
                    service.listeningModeProperty().get()
                        ? rb.getString("button.cancel")
                        : rb.getString("button.disconnect"),
                service.listeningModeProperty()));
    disconnectBtn.disableProperty().bind(connectBtn.disabledProperty().not());

    fullScreenBtn.selectedProperty().bindBidirectional(service.fullScreenProperty());
    fullScreenBtn
        .selectedProperty()
        .addListener((l, o, n) -> fullScreenBtn.pseudoClassStateChanged(WINDOW_CLASS, n));

    progress.visibleProperty().bind(service.connectingProperty());
    zoomSlider.valueProperty().bindBidirectional(service.zoomLevelProperty());

    vncView
        .getView()
        .setOnScroll(e ->
            service
                .zoomLevelProperty()
                .set(service.zoomLevelProperty().get() + (e.getDeltaY() > 0.0 ? 0.01 : -0.01)));

    service
        .zoomLevelProperty()
        .addListener((l, o, z) ->
            statusProperty.set(
                MessageFormat.format(
                    rb.getString("status.zoom.scale"), Math.floor(z.doubleValue() * 100))));

    service
        .protocolStateProperty()
        .addListener((l, o, event) ->
            Platform.runLater(() -> {
              switch (event) {
                case LISTENING:
                  statusProperty.set(rb.getString("status.listening"));
                  break;
                case CLOSED:
                  statusProperty.set(rb.getString("status.closed"));
                  break;
                case HANDSHAKE_STARTED:
                  ProtocolConfiguration config = service.getConfiguration();
                  statusProperty.set(
                      MessageFormat.format(
                          rb.getString("status.try.connect"), config.getHost(), config.getPort()));
                  break;
                case HANDSHAKE_COMPLETE:
                  statusProperty.set(rb.getString("status.open"));
                  gearBtn.setSelected(false);
                  break;
                case SECURITY_FAILED:
                  statusProperty.set(rb.getString("status.auth.failed"));
                  break;
                case SECURITY_COMPLETE:
                  statusProperty.set(rb.getString("status.auth.done"));
                  break;
                default:
                  break;
              }
            }));

    service
        .connectedProperty()
        .addListener((l, o, n) -> Platform.runLater(() -> connectBtn.setDisable(n)));

    service
        .connectingProperty()
        .addListener((l, o, n) ->
            Platform.runLater(() -> gearBtn.pseudoClassStateChanged(CONNECT_CLASS, n)));
    service
        .onlineProperty()
        .addListener(
            (l, o, n) -> Platform.runLater(() -> gearBtn.pseudoClassStateChanged(ONLINE_CLASS, n)));

    service
        .exceptionCaughtProperty()
        .addListener((l, o, n) -> {
          if (n == null) {
            return;
          }
          Platform.runLater(() -> showErrorDialog(n));
        });

    service.bellProperty().addListener(l -> bell());
  }

  @FXML
  void connect(ActionEvent event) {
    service.connect();
  }

  @FXML
  void disconnect(ActionEvent event) {
    service.disconnect();
  }

  private void showErrorDialog(Throwable cause) {
    VncException vnc = VncException.from(cause);
    String message = vnc.getLocalizedMessage();
    statusProperty.set(message);

    if (errorDialogShowing || cause == lastShownError || vnc == lastShownError) {
      return;
    }
    lastShownError = vnc;
    errorDialogShowing = true;
    try {
      Alert alert = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
      if (mainPane.getScene() != null) {
        alert.initOwner(mainPane.getScene().getWindow());
        alert.getDialogPane().getStylesheets().addAll(mainPane.getScene().getStylesheets());
      }
      alert.setTitle(errorTitleFor(vnc));
      alert.setHeaderText(errorTitleFor(vnc) + " (" + vnc.getErrorCode().name() + ")");
      alert.showAndWait();
    } finally {
      errorDialogShowing = false;
    }
  }

  private static String errorTitleFor(VncException ex) {
    if (ex instanceof AuthenticationException) {
      return "Authentication Error";
    }
    if (ex instanceof ConnectionException) {
      return "Connection Error";
    }
    if (ex instanceof ProtocolException) {
      return "Protocol Error";
    }
    return "VNC Error";
  }

  private void bell() {
    long time = System.currentTimeMillis();
    if (lastPing > time - 2000) {
      return;
    }
    lastPing = time;
    Toolkit.getDefaultToolkit().beep();
    Platform.runLater(() -> statusProperty.set("Bell"));
  }
}
