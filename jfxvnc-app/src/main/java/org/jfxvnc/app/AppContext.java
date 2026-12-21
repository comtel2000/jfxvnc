package org.jfxvnc.app;

import org.jfxvnc.app.persist.SessionContext;
import org.jfxvnc.app.presentation.MainViewPresenter;
import org.jfxvnc.app.presentation.about.AboutViewPresenter;
import org.jfxvnc.app.presentation.connect.ConnectViewPresenter;
import org.jfxvnc.app.presentation.detail.DetailViewPresenter;
import org.jfxvnc.app.presentation.info.InfoViewPresenter;
import org.jfxvnc.app.presentation.vnc.VncViewPresenter;
import org.jfxvnc.ui.service.VncRenderService;

/** Lightweight application context replacing afterburner.fx dependency injection. */
public final class AppContext {

  private final SessionContext sessionContext;
  private final VncRenderService vncService;

  public AppContext() {
    this(new SessionContext(), new VncRenderService());
  }

  public AppContext(SessionContext sessionContext, VncRenderService vncService) {
    this.sessionContext = sessionContext;
    this.vncService = vncService;
  }

  public SessionContext getSessionContext() {
    return sessionContext;
  }

  public VncRenderService getVncService() {
    return vncService;
  }

  public Object createController(Class<?> type) {
    if (type == MainViewPresenter.class) {
      return new MainViewPresenter(this);
    }
    if (type == DetailViewPresenter.class) {
      return new DetailViewPresenter(this);
    }
    if (type == ConnectViewPresenter.class) {
      return new ConnectViewPresenter(sessionContext, vncService);
    }
    if (type == InfoViewPresenter.class) {
      return new InfoViewPresenter(sessionContext, vncService);
    }
    if (type == VncViewPresenter.class) {
      return new VncViewPresenter(sessionContext, vncService);
    }
    if (type == AboutViewPresenter.class) {
      return new AboutViewPresenter();
    }
    try {
      return type.getDeclaredConstructor().newInstance();
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Failed to instantiate controller: " + type.getName(), e);
    }
  }

  public void shutdown() {
    sessionContext.saveSession();
    vncService.disconnect();
  }
}
