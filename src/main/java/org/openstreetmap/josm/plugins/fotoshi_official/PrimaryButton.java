// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import javax.swing.*;

/** The single branded action uses the same shape and behavior as secondary controls. */
final class PrimaryButton extends ViewerButton {
  private static final long serialVersionUID = 1L;

  PrimaryButton(String text) {
    super(text);
  }

  @Override
  protected Color surfaceFill() {
    if (!isEnabled()) return super.surfaceFill();
    if (getModel().isPressed()) return new Color(0xFFCE66);
    if (getModel().isRollover()) return new Color(0xFFE3A6);
    return PhotoPositions.NORMAL;
  }

  @Override
  protected Color outline() {
    return isEnabled() ? new Color(0xFF7900) : null;
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    setForeground(isEnabled() ? new Color(0x30281F) : UIManager.getColor("Button.foreground"));
    super.paintComponent(graphics);
  }
}
