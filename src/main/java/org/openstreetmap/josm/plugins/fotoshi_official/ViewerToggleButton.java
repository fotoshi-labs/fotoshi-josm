// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import javax.swing.*;

/** Same compact shape, with an explicit selected state for the native wireframe action. */
final class ViewerToggleButton extends JToggleButton {
  private static final long serialVersionUID = 1L;

  ViewerToggleButton() {
    setContentAreaFilled(false);
    setOpaque(false);
    setBorderPainted(false);
    setRolloverEnabled(true);
    setMargin(new Insets(4, 9, 4, 9));
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    Color base = UIManager.getColor(isSelected() ? "ToggleButton.select" : "Button.background");
    if (base == null) base = Color.LIGHT_GRAY;
    ViewerButton.paintSurface(this, graphics, base);
    super.paintComponent(graphics);
  }
}
