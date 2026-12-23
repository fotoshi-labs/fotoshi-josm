// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import javax.swing.*;

/** Small rounded desktop controls; Swing retains actions, keyboard behavior and accessibility. */
class ViewerButton extends JButton {
  private static final long serialVersionUID = 1L;

  ViewerButton(String text) {
    super(text);
    setContentAreaFilled(false);
    setOpaque(false);
    setBorderPainted(false);
    setRolloverEnabled(true);
    setMargin(new Insets(4, 9, 4, 9));
  }

  protected Color fill() {
    Color base = UIManager.getColor("Button.background");
    if (base == null) base = Color.LIGHT_GRAY;
    return base;
  }

  protected Color surfaceFill() {
    return stateFill(this, fill());
  }

  protected Color outline() {
    return null;
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    paintSurface(this, graphics, surfaceFill(), outline());
    super.paintComponent(graphics);
  }

  private static Color stateFill(AbstractButton button, Color fill) {
    if (button.isEnabled() && button.getModel().isPressed()) return fill.darker().darker();
    if (button.isEnabled() && button.getModel().isRollover()) return fill.darker();
    return fill;
  }

  static void paintSurface(AbstractButton button, Graphics graphics, Color background) {
    paintSurface(button, graphics, stateFill(button, background), null);
  }

  private static void paintSurface(
      AbstractButton button, Graphics graphics, Color background, Color outline) {
    Graphics2D g = (Graphics2D) graphics.create();
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(background);
      g.fillRoundRect(1, 1, button.getWidth() - 3, button.getHeight() - 3, 8, 8);
      Color foreground = UIManager.getColor("Button.foreground");
      if (foreground == null) foreground = Color.DARK_GRAY;
      g.setColor(
          outline == null
              ? new Color(foreground.getRed(), foreground.getGreen(), foreground.getBlue(), 90)
              : outline);
      g.drawRoundRect(1, 1, button.getWidth() - 3, button.getHeight() - 3, 8, 8);
      if (button.isFocusOwner()) {
        Color focus = UIManager.getColor("Component.focusColor");
        g.setColor(focus == null ? foreground : focus);
        g.setStroke(new BasicStroke(1.5f));
        g.drawRoundRect(3, 3, button.getWidth() - 7, button.getHeight() - 7, 6, 6);
      }
    } finally {
      g.dispose();
    }
  }
}
