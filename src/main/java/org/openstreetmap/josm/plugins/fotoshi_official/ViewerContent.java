// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import javax.swing.*;

/** Track a narrow sidebar's width; allow vertical scrolling rather than clipping actions. */
final class ViewerContent extends JPanel implements Scrollable {
  private static final long serialVersionUID = 1L;
  private final PhotoCanvas canvas;

  ViewerContent(PhotoCanvas canvas) {
    super(new BorderLayout(0, 10));
    this.canvas = canvas;
  }

  @Override
  public Dimension getPreferredSize() {
    int width = getParent() instanceof JViewport viewport ? viewport.getWidth() : 532;
    canvas.setPreferredSize(new Dimension(0, Math.min(350, Math.max(140, (int) (width * .65)))));
    Dimension size = super.getPreferredSize();
    return new Dimension(width, size.height);
  }

  @Override
  public Dimension getPreferredScrollableViewportSize() {
    return new Dimension(532, 700);
  }

  @Override
  public int getScrollableUnitIncrement(Rectangle bounds, int orientation, int direction) {
    return 24;
  }

  @Override
  public int getScrollableBlockIncrement(Rectangle bounds, int orientation, int direction) {
    return Math.max(24, bounds.height - 24);
  }

  @Override
  public boolean getScrollableTracksViewportWidth() {
    return true;
  }

  @Override
  public boolean getScrollableTracksViewportHeight() {
    return getParent() instanceof JViewport viewport
        && viewport.getHeight() >= getPreferredSize().height;
  }
}
