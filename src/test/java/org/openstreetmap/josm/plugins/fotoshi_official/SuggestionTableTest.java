// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.event.MouseEvent;
import javax.swing.*;
import org.openstreetmap.josm.data.Preferences;
import org.openstreetmap.josm.spi.preferences.Config;

/** Exercises table editing and the actual row-action hit targets without network access. */
public final class SuggestionTableTest {
  private SuggestionTableTest() {}

  public static void main(String[] args) throws Exception {
    Config.setPreferencesInstance(new Preferences());
    SwingUtilities.invokeAndWait(
        () -> {
          SuggestionTable review = new SuggestionTable();
          JTextField key = new JTextField("name"), value = new JTextField("Suggested name");
          JButton add = new JButton("Add"), copy = new JButton("Copy");
          int[] applied = {0};
          add.addActionListener(
              e -> {
                check(value.getText().equals("Edited name"), "Commit edit before action");
                applied[0]++;
              });
          JPanel actions = new JPanel();
          actions.add(add);
          actions.add(copy);
          review.addRow(
              key,
              value,
              k -> k.equals("name") ? "Existing name" : null,
              actions,
              new JLabel("Photo evidence"));
          JTable table = review.table;
          table.setSize(650, 120);
          table.doLayout();
          check(table.getRowCount() == 1 && table.getColumnCount() == 4, "Key/value/actions table");
          check(
              add.getText().isEmpty()
                  && add.getIcon() != null
                  && "Add".equals(add.getToolTipText()),
              "Icon and tooltip");
          check(
              "Add".equals(add.getAccessibleContext().getAccessibleName()),
              "Accessible action name");
          int listeners = add.getPropertyChangeListeners("text").length;
          for (int i = 0; i < 5; i++) add.setText("Replace…");
          check(
              add.getPropertyChangeListeners("text").length == listeners,
              "No duplicate icon listeners");
          check("Existing name".equals(table.getValueAt(0, 2)), "Show actual current value");
          check(!table.isCellEditable(0, 2), "Current value is read-only");
          table.getModel().setValueAt("website", 0, 0);
          check("Not set".equals(table.getValueAt(0, 2)), "Current column follows edited key");
          table.getModel().setValueAt("name", 0, 0);
          check(table.editCellAt(0, 1), "Edit proposed value");
          ((JTextField) table.getEditorComponent()).setText("Edited name");
          Rectangle cell = table.getCellRect(0, 3, true);
          actions.setSize(cell.width, cell.height);
          actions.doLayout();
          Point hit =
              new Point(
                  cell.x + add.getX() + add.getWidth() / 2,
                  cell.y + add.getY() + add.getHeight() / 2);
          MouseEvent click =
              new MouseEvent(
                  table,
                  MouseEvent.MOUSE_CLICKED,
                  System.currentTimeMillis(),
                  0,
                  hit.x,
                  hit.y,
                  1,
                  false,
                  MouseEvent.BUTTON1);
          table.dispatchEvent(click);
          check(applied[0] == 1, "Single click invokes intended row action once");
          check(
              table.getToolTipText(click).contains("Existing name")
                  && table.getToolTipText(click).contains("Edited name"),
              "Hover explains replacement direction");
          add.setEnabled(false);
          table.dispatchEvent(click);
          check(applied[0] == 1, "Disabled action cannot run");
          JTextField reference = new JTextField("address");
          reference.setEditable(false);
          review.addRow(
              reference,
              new JTextField("Example address"),
              k -> null,
              new JPanel(),
              new JLabel("Reference only"));
          check("Not set".equals(table.getValueAt(1, 2)), "Absent tag is explicit");
          check(!table.isCellEditable(1, 0), "Reference key stays read-only");
          JTextField addedKey = new JTextField("payment:cash"), addedValue = new JTextField("yes");
          addedKey.setEnabled(false);
          addedValue.setEnabled(false);
          review.addRow(addedKey, addedValue, k -> "yes", new JPanel(), new JLabel("Added"));
          table.prepareRenderer(table.getCellRenderer(2, 1), 2, 1);
          Component normal = table.prepareRenderer(table.getCellRenderer(1, 1), 1, 1);
          check(
              normal.getForeground().equals(table.getForeground()),
              "Disabled row styling does not leak");
          check(table.getActionMap().get("rowActions") != null, "Keyboard row actions available");
          value.setText("<html><b>Literal metadata</b>");
          Component renderer = table.prepareRenderer(table.getCellRenderer(0, 1), 0, 1);
          check(
              ((JComponent) renderer)
                      .getClientProperty(javax.swing.plaf.basic.BasicHTML.propertyKey)
                  == null,
              "Values remain plain text");
          review.clearRows();
          check(table.getRowCount() == 0, "Refresh clears old rows");
        });
    System.out.println(
        "SUGGESTION_TABLE_TEST_PASS: editing, single-click hit targets, disabled actions, tooltips,"
            + " accessibility and plain text");
  }

  private static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }
}
