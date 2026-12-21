package org.jfxvnc.app.presentation.detail;

import java.net.URL;
import java.util.ResourceBundle;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Accordion;
import javafx.scene.control.TitledPane;
import org.jfxvnc.app.AppContext;
import org.jfxvnc.app.presentation.about.AboutView;
import org.jfxvnc.app.presentation.connect.ConnectView;
import org.jfxvnc.app.presentation.info.InfoView;

public class DetailViewPresenter implements Initializable {

  private final AppContext appContext;

  public DetailViewPresenter(AppContext appContext) {
    this.appContext = appContext;
  }

  @FXML private Accordion detailPane;

  @Override
  public void initialize(URL location, ResourceBundle resources) {

    ConnectView connectView = new ConnectView(appContext);
    InfoView infoView = new InfoView(appContext);
    AboutView aboutView = new AboutView(appContext);
    detailPane.setMinWidth(0.0);
    detailPane
        .getPanes()
        .addAll(
            (TitledPane) connectView.getView(),
            (TitledPane) infoView.getView(),
            (TitledPane) aboutView.getView());
    detailPane.setExpandedPane((TitledPane) connectView.getView());

    detailPane
        .expandedPaneProperty()
        .addListener((observable, oldValue, newValue) ->
            Platform.runLater(() -> {
              if (detailPane.getExpandedPane() == null) {
                // keep first view open
                detailPane.setExpandedPane(detailPane.getPanes().get(0));
              }
            }));
  }
}
