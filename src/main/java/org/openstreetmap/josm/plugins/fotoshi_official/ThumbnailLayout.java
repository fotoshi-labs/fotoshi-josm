// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;

/** Flow layout whose preferred height includes wrapped thumbnail rows in a narrow dock. */
final class ThumbnailLayout extends FlowLayout {
  private static final long serialVersionUID = 1L;

  ThumbnailLayout() {
    super(FlowLayout.LEFT, 6, 3);
  }

  @Override
  public Dimension preferredLayoutSize(Container parent) {
    synchronized (parent.getTreeLock()) {
      int width = parent.getWidth() > 0 ? parent.getWidth() : 500;
      Insets insets = parent.getInsets();
      int limit = Math.max(1, width - insets.left - insets.right - 2 * getHgap());
      int x = 0, height = 0, rowHeight = 0;
      for (Component component : parent.getComponents())
        if (component.isVisible()) {
          Dimension size = component.getPreferredSize();
          if (x > 0 && x + getHgap() + size.width > limit) {
            height += rowHeight + getVgap();
            x = 0;
            rowHeight = 0;
          }
          x += (x == 0 ? 0 : getHgap()) + size.width;
          rowHeight = Math.max(rowHeight, size.height);
        }
      return new Dimension(width, height + rowHeight + 2 * getVgap() + insets.top + insets.bottom);
    }
  }
}
