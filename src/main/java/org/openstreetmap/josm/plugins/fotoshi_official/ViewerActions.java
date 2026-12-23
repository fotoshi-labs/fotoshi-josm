// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.event.*;
import java.util.List;
import javax.swing.JPanel;

/** Full-width native action buttons, with as many equal columns as their labels allow. */
final class ViewerActions extends JPanel {
  private static final long serialVersionUID = 1L;
  private static final int GAP = 6;
  private int previousWidth = -1;
  private final int maximumColumns;

  ViewerActions(Component... buttons) {
    this(3, buttons);
  }

  ViewerActions(int maximumColumns, Component... buttons) {
    super(null);
    this.maximumColumns = maximumColumns;
    setAlignmentX(Component.LEFT_ALIGNMENT);
    for (Component button : buttons) add(button);
    addComponentListener(
        new ComponentAdapter() {
          @Override
          public void componentResized(ComponentEvent event) {
            if (previousWidth != getWidth()) {
              previousWidth = getWidth();
              revalidate();
            }
          }
        });
  }

  private List<Component> buttons() {
    return java.util.Arrays.stream(getComponents()).filter(Component::isVisible).toList();
  }

  private List<List<Component>> rows(List<Component> buttons, int width) {
    List<List<Component>> rows = new java.util.ArrayList<>();
    List<Component> row = new java.util.ArrayList<>();
    int used = 0;
    for (Component button : buttons) {
      int preferred = button.getPreferredSize().width;
      if (!row.isEmpty() && (row.size() == maximumColumns || used + GAP + preferred > width)) {
        rows.add(List.copyOf(row));
        row.clear();
        used = 0;
      }
      used += (row.isEmpty() ? 0 : GAP) + preferred;
      row.add(button);
    }
    if (!row.isEmpty()) rows.add(List.copyOf(row));
    return rows;
  }

  @Override
  public Dimension getPreferredSize() {
    List<Component> buttons = buttons();
    Insets insets = getInsets();
    int longest = buttons.stream().mapToInt(b -> b.getPreferredSize().width).max().orElse(1);
    int width = getWidth() > 0 ? getWidth() : longest * 2 + GAP + insets.left + insets.right;
    int count = rows(buttons, width - insets.left - insets.right).size();
    int height = buttons.stream().mapToInt(b -> b.getPreferredSize().height).max().orElse(0);
    return new Dimension(
        width, count * height + Math.max(0, count - 1) * GAP + insets.top + insets.bottom);
  }

  @Override
  public Dimension getMinimumSize() {
    List<Component> buttons = buttons();
    return new Dimension(
        buttons.stream().mapToInt(b -> b.getPreferredSize().width).max().orElse(1),
        getPreferredSize().height);
  }

  @Override
  public void doLayout() {
    List<Component> buttons = buttons();
    Insets insets = getInsets();
    int width = Math.max(1, getWidth() - insets.left - insets.right);
    int height = buttons.stream().mapToInt(b -> b.getPreferredSize().height).max().orElse(0);
    int y = insets.top;
    for (List<Component> row : rows(buttons, width)) {
      int preferred = row.stream().mapToInt(b -> b.getPreferredSize().width).sum();
      int extra = width - GAP * (row.size() - 1) - preferred;
      int x = insets.left;
      for (int i = 0; i < row.size(); i++) {
        Component button = row.get(i);
        int size =
            Math.max(
                1,
                button.getPreferredSize().width
                    + ((i + 1) * extra / row.size() - i * extra / row.size()));
        button.setBounds(x, y, size, height);
        x += size + GAP;
      }
      y += height + GAP;
    }
  }
}
