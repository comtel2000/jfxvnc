package org.jfxvnc.app.presentation.about;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.jfxvnc.app.AppContext;
import org.junit.jupiter.api.Test;

class AboutViewTest {

  @Test
  void aboutViewPresenterInstantiation() {
    AppContext context = new AppContext();
    Object presenter = context.createController(AboutViewPresenter.class);
    assertNotNull(presenter);
    assertInstanceOf(AboutViewPresenter.class, presenter);
  }
}
