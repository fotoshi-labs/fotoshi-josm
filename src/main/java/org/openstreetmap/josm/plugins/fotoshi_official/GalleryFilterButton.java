// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.util.*;
import java.util.function.Consumer;
import javax.swing.*;

/** Modeless checkbox popover: changing one checkbox leaves the others reachable. */
final class GalleryFilterButton extends ViewerButton {
  private static final long serialVersionUID = 1L;
  private transient java.util.List<PhotoFilters.Option> options = PhotoFilters.bundled();
  private transient Set<String> selected = PhotoFilters.all(options);
  private transient Consumer<Set<String>> changed = value -> {};
  private final JPopupMenu popup = new JPopupMenu();

  GalleryFilterButton() {
    super("");
    setIcon(new org.openstreetmap.josm.tools.ImageProvider("dialogs/filter").setSize(18, 18).get());
    setPreferredSize(new Dimension(28, 25));
    setToolTipText(tr("Filter photos"));
    getAccessibleContext().setAccessibleName(tr("Filter photos"));
    addActionListener(
        e -> {
          buildMenu();
          popup.show(
              this,
              Math.min(0, getWidth() - popup.getPreferredSize().width),
              -popup.getPreferredSize().height - 4);
        });
    setEnabled(false);
  }

  void onChange(Consumer<Set<String>> callback) {
    changed = callback;
  }

  Set<String> selection() {
    return selected;
  }

  java.util.List<PhotoFilters.Option> options() {
    return options;
  }

  void configure(java.util.List<PhotoFilters.Option> value, boolean available) {
    popup.setVisible(false);
    options = value;
    selected = PhotoFilters.all(options);
    setEnabled(available);
    repaint();
  }

  void selection(Set<String> value) {
    selected = Set.copyOf(value);
    repaint();
  }

  boolean active() {
    return !selected.containsAll(PhotoFilters.all(options));
  }

  @Override
  protected Color fill() {
    return active() ? new Color(0xFFE5CF) : super.fill();
  }

  private void buildMenu() {
    popup.removeAll();
    JPanel rows = new JPanel();
    rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
    rows.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
    JLabel heading = PlainText.label();
    heading.setText(tr("Photo types"));
    heading.setFont(heading.getFont().deriveFont(Font.BOLD));
    rows.add(heading);
    JCheckBox all = new JCheckBox(tr("All photos"), !active());
    rows.add(all);
    rows.add(new JSeparator());
    var boxes = new LinkedHashMap<String, JCheckBox>();
    for (var option : options) {
      JCheckBox box = new JCheckBox(PhotoFilters.label(option), selected.contains(option.id()));
      box.putClientProperty("html.disable", true);
      rows.add(box);
      boxes.put(option.id(), box);
      box.addActionListener(
          e -> {
            var next = new HashSet<>(selected);
            if (box.isSelected()) next.add(option.id());
            else next.remove(option.id());
            selected = Set.copyOf(next);
            all.setSelected(!active());
            repaint();
            changed.accept(selected);
          });
    }
    all.addActionListener(
        e -> {
          selected = all.isSelected() ? PhotoFilters.all(options) : Set.of();
          boxes.values().forEach(box -> box.setSelected(all.isSelected()));
          repaint();
          changed.accept(selected);
        });
    popup.add(rows);
  }

  void closePopup() {
    popup.setVisible(false);
  }

  static final class CameraIcon implements Icon {

    public int getIconWidth() {
      return 16;
    }

    public int getIconHeight() {
      return 16;
    }

    public void paintIcon(Component c, Graphics graphics, int x, int y) {
      Graphics2D g = (Graphics2D) graphics.create();
      try {
        g.translate(x, y);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(
            c.isEnabled() ? c.getForeground() : UIManager.getColor("Label.disabledForeground"));
        g.drawRoundRect(1, 4, 14, 10, 2, 2);
        g.drawPolyline(new int[] {4, 5, 10, 11}, new int[] {4, 2, 2, 4}, 4);
        g.drawOval(5, 6, 6, 6);
      } finally {
        g.dispose();
      }
    }
  }
}
