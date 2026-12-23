// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import org.openstreetmap.josm.data.osm.OsmPrimitive;

/** Editable, opt-out review of exactly the tags the mapper chooses to write. */
final class TagReviewTable extends JTable {
  private static final long serialVersionUID = 1L;
  private final DefaultTableModel rows;
  private transient Map<String, String> current = Map.of();

  TagReviewTable(List<Map<String, String>> groups) {
    rows =
        new DefaultTableModel(new Object[] {tr("Use"), tr("Key"), tr("Value"), tr("Current")}, 0) {
          @Override
          public Class<?> getColumnClass(int column) {
            return column == 0 ? Boolean.class : String.class;
          }

          @Override
          public boolean isCellEditable(int row, int column) {
            return column < 3;
          }
        };
    setModel(rows);
    rows.addTableModelListener(
        event -> {
          if (event.getColumn() == 1
              && event.getFirstRow() >= 0
              && event.getFirstRow() < rows.getRowCount()) {
            int row = event.getFirstRow();
            rows.setValueAt(
                current.getOrDefault(String.valueOf(rows.getValueAt(row, 1)), ""), row, 3);
          }
        });
    groups.forEach(
        group -> group.forEach((key, value) -> rows.addRow(new Object[] {true, key, value, ""})));
    getColumnModel().getColumn(0).setMaxWidth(48);
    getColumnModel().getColumn(1).setPreferredWidth(140);
    getColumnModel().getColumn(2).setPreferredWidth(240);
    setRowHeight(Math.max(24, getRowHeight() + 6));
    putClientProperty("terminateEditOnFocusLost", true);
    setPreferredScrollableViewportSize(new Dimension(620, 300));
  }

  void addTag() {
    rows.addRow(new Object[] {true, "", "", ""});
  }

  void surveyDate(String date) {
    for (int row = 0; row < rows.getRowCount(); row++)
      if ("survey:date".equals(rows.getValueAt(row, 1))) return;
    rows.addRow(new Object[] {false, "survey:date", date, ""});
  }

  void suggestions(FotoshiSuggestions suggestions) {
    for (var item : suggestions.items())
      if (!item.reference() && !item.hours())
        rows.addRow(new Object[] {false, item.key(), item.value(), ""});
  }

  void target(OsmPrimitive primitive) {
    current = primitive == null ? Map.of() : Map.copyOf(primitive.getKeys());
    for (int i = 0; i < rows.getRowCount(); i++)
      rows.setValueAt(current.getOrDefault(String.valueOf(rows.getValueAt(i, 1)), ""), i, 3);
  }

  Map<String, String> values() {
    if (isEditing() && !getCellEditor().stopCellEditing())
      throw new IllegalArgumentException(tr("Review the tags before adding."));
    Map<String, String> result = new LinkedHashMap<>();
    for (int i = 0; i < rows.getRowCount(); i++)
      if (Boolean.TRUE.equals(rows.getValueAt(i, 0))) {
        String key = String.valueOf(rows.getValueAt(i, 1)),
            value = String.valueOf(rows.getValueAt(i, 2));
        MappingEdits.validateTags(Map.of(key, value));
        if (result.putIfAbsent(key, value) != null)
          throw new IllegalArgumentException(tr("Duplicate tag key: {0}", key));
      }
    if (result.isEmpty()) throw new IllegalArgumentException(tr("Select at least one tag."));
    return result;
  }

  Map<String, String> previous() {
    return current;
  }
}
