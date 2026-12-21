package org.jfxvnc.app.presentation;

import java.io.IOException;
import java.net.URL;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.ResourceBundle;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import org.jfxvnc.app.AppContext;

/** Lightweight convention-based FXML view loader with zero external dependencies. */
public abstract class FxmlView {

  private final AppContext context;
  private Parent view;
  private Object presenter;

  protected FxmlView(AppContext context) {
    this.context = Objects.requireNonNull(context, "context must not be null");
  }

  public Parent getView() {
    if (view == null) {
      load();
    }
    return view;
  }

  public Object getPresenter() {
    if (view == null) {
      load();
    }
    return presenter;
  }

  private void load() {
    String conventionalName = getConventionalName();
    URL fxmlUrl = getClass().getResource(conventionalName + ".fxml");
    if (fxmlUrl == null) {
      throw new IllegalStateException("Cannot find FXML resource: " + conventionalName + ".fxml");
    }

    ResourceBundle bundle = loadResourceBundle(conventionalName);
    FXMLLoader loader = new FXMLLoader(fxmlUrl, bundle);
    loader.setControllerFactory(context::createController);
    try {
      view = loader.load();
      presenter = loader.getController();
    } catch (IOException e) {
      throw new IllegalStateException("Failed to load FXML view: " + fxmlUrl, e);
    }

    URL cssUrl = getClass().getResource(conventionalName + ".css");
    if (cssUrl != null) {
      view.getStylesheets().add(cssUrl.toExternalForm());
    }
  }

  private String getConventionalName() {
    String simpleName = getClass().getSimpleName().toLowerCase();
    if (simpleName.endsWith("view")) {
      return simpleName.substring(0, simpleName.length() - 4);
    }
    return simpleName;
  }

  private ResourceBundle loadResourceBundle(String conventionalName) {
    String bundleName = getClass().getPackageName() + "." + conventionalName;
    try {
      return ResourceBundle.getBundle(bundleName);
    } catch (MissingResourceException ignored) {
      return null;
    }
  }
}
