// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import javax.swing.*;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.dialogs.ToggleDialog;
import org.openstreetmap.josm.spi.preferences.Config;

/** Native JOSM docking, detaching, visibility and geometry persistence. */
final class ViewerDock extends ToggleDialog {
  private static final long serialVersionUID = 1L;

  private static String icon() {
    // Preserve the initial floating viewer for existing users; subsequent choices are native prefs.
    if (Config.getPref().get("fotoshi.docked", "").isEmpty())
      Config.getPref().putBoolean("fotoshi.docked", false);
    return "fotoshi";
  }

  ViewerDock(JComponent content) {
    super(tr("Fotoshi | Place Photos"), icon(), tr("View Fotoshi photos"), null, 500, false);
    createLayout(content, false, java.util.List.of());
    MainApplication.getMap().addToggleDialog(this);
  }

  @Override
  public void destroy() {
    if (titleBar != null) super.destroy();
  }

  JDialog window() {
    return detachedDialog;
  }

  @Override
  protected Dimension getDefaultDetachedSize() {
    Rectangle available =
        GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    return new Dimension(Math.min(560, available.width - 32), Math.min(780, available.height - 32));
  }

  void open() {
    if (!isDialogShowing() || isDialogInCollapsedView()) unfurlDialog();
    if (detachedDialog != null) detachedDialog.toFront();
  }

  void dockViewer() {
    if (detachedDialog != null)
      detachedDialog.dispatchEvent(
          new java.awt.event.WindowEvent(
              detachedDialog, java.awt.event.WindowEvent.WINDOW_CLOSING));
  }
}
