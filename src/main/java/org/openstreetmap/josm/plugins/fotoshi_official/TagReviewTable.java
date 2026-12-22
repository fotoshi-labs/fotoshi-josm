// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

final class TagReviewTable extends JTable {
  private static final long serialVersionUID = 1L;
  private final DefaultTableModel rows =
      new DefaultTableModel(new Object[] {tr("Use"), tr("Key"), tr("Value")}, 0) {
        @Override
        public Class<?> getColumnClass(int column) {
          return column == 0 ? Boolean.class : String.class;
        }
      };

  TagReviewTable(Map<String, String> tags) {
    setModel(rows);
    tags.forEach((key, value) -> rows.addRow(new Object[] {true, key, value}));
    getColumnModel().getColumn(0).setMaxWidth(55);
    setRowHeight(Math.max(24, getRowHeight() + 4));
    setPreferredScrollableViewportSize(new Dimension(520, 220));
    putClientProperty("terminateEditOnFocusLost", true);
  }

  JPanel panel() {
    var panel = new JPanel(new BorderLayout(0, 6));
    panel.add(
        new JLabel(tr("Review and edit tags before choosing the geometry.")), BorderLayout.NORTH);
    panel.add(new JScrollPane(this));
    var add = new JButton(tr("Add tag"));
    add.addActionListener(e -> rows.addRow(new Object[] {true, "", ""}));
    panel.add(add, BorderLayout.SOUTH);
    return panel;
  }

  Map<String, String> values() {
    if (isEditing() && !getCellEditor().stopCellEditing())
      throw new IllegalArgumentException(tr("Review tags"));
    var tags = new LinkedHashMap<String, String>();
    for (int i = 0; i < rows.getRowCount(); i++) {
      if (!Boolean.TRUE.equals(rows.getValueAt(i, 0))) continue;
      String key = String.valueOf(rows.getValueAt(i, 1));
      String value = String.valueOf(rows.getValueAt(i, 2));
      if (key.isBlank()
          || value.isBlank()
          || key.length() > 255
          || value.length() > 255
          || key.chars().anyMatch(Character::isISOControl)
          || value.chars().anyMatch(Character::isISOControl))
        throw new IllegalArgumentException(tr("Invalid tag: {0}", key));
      if (tags.putIfAbsent(key, value) != null)
        throw new IllegalArgumentException(tr("Duplicate tag key: {0}", key));
    }
    if (tags.isEmpty()) throw new IllegalArgumentException(tr("Select at least one tag."));
    return tags;
  }
}
