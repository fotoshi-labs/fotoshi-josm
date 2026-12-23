// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.table.*;

/** Editable tag rows with compact actions and a separate evidence pane. */
final class SuggestionTable extends JPanel {
  private static final long serialVersionUID = 1L;

  private record Row(
      JTextField key,
      JTextField value,
      java.util.function.Function<String, String> current,
      JPanel actions,
      JComponent details) {}

  private final transient List<Row> rows = new ArrayList<>();
  private final transient java.util.Map<JTextField, DefaultCellEditor> editors =
      new java.util.IdentityHashMap<>();
  private final JPanel details = new JPanel(new BorderLayout());
  private final AbstractTableModel model =
      new AbstractTableModel() {
        public int getRowCount() {
          return rows.size();
        }

        public int getColumnCount() {
          return 4;
        }

        public String getColumnName(int column) {
          return switch (column) {
            case 0 -> tr("Key");
            case 1 -> tr("Suggested value");
            case 2 -> tr("Current value");
            default -> tr("Actions");
          };
        }

        public Object getValueAt(int row, int column) {
          Row entry = rows.get(row);
          return switch (column) {
            case 0 -> entry.key().getText();
            case 1 -> entry.value().getText();
            case 2 -> currentValue(row) == null ? tr("Not set") : currentValue(row);
            default -> "";
          };
        }

        public boolean isCellEditable(int row, int column) {
          if (column >= 2) return false;
          JTextField field = field(row, column);
          return field.isEnabled() && field.isEditable();
        }

        public void setValueAt(Object value, int row, int column) {
          field(row, column).setText(String.valueOf(value));
          fireTableRowsUpdated(row, row);
        }
      };
  final JTable table =
      new JTable(model) {
        @Override
        public TableCellEditor getCellEditor(int row, int column) {
          return column < 2
              ? editors.computeIfAbsent(field(row, column), DefaultCellEditor::new)
              : super.getCellEditor(row, column);
        }

        @Override
        public String getToolTipText(MouseEvent event) {
          int row = rowAtPoint(event.getPoint()), column = columnAtPoint(event.getPoint());
          if (row < 0 || column < 0) return null;
          if (column == 3) {
            JButton button = buttonAt(row, event.getPoint());
            if (button == null) return null;
            if (tr("Replace…").equals(button.getAccessibleContext().getAccessibleName())) {
              Row entry = rows.get(row);
              return PlainText.tooltip(
                  tr(
                      "Replace {0}={1} with {2}?",
                      entry.key().getText(), currentValue(row), entry.value().getText()));
            }
            return button.getToolTipText();
          }
          if (column == 2) return PlainText.tooltip(String.valueOf(model.getValueAt(row, column)));
          JTextField field = field(row, column);
          return field.getToolTipText() == null
              ? PlainText.tooltip(field.getText())
              : field.getToolTipText();
        }
      };

  SuggestionTable() {
    super(new BorderLayout(0, 8));
    table.setRowHeight(34);
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setShowGrid(true);
    table.setIntercellSpacing(new Dimension(1, 1));
    table.setFillsViewportHeight(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.putClientProperty("terminateEditOnFocusLost", true);
    table.getColumnModel().getColumn(0).setPreferredWidth(170);
    table.getColumnModel().getColumn(1).setPreferredWidth(260);
    table.getColumnModel().getColumn(2).setPreferredWidth(240);
    TableColumn actions = table.getColumnModel().getColumn(3);
    actions.setMinWidth(112);
    actions.setMaxWidth(112);
    actions.setCellRenderer(
        (t, value, selected, focus, row, column) -> {
          JPanel panel = rows.get(row).actions();
          panel.setBackground(selected ? t.getSelectionBackground() : t.getBackground());
          return panel;
        });
    DefaultTableCellRenderer text =
        new DefaultTableCellRenderer() {
          {
            putClientProperty("html.disable", true);
          }

          @Override
          public Component getTableCellRendererComponent(
              JTable t, Object value, boolean selected, boolean focus, int row, int column) {
            super.getTableCellRendererComponent(t, value, selected, focus, row, column);
            putClientProperty("html.disable", true);
            setText(String.valueOf(value));
            setFont(t.getFont().deriveFont(column == 0 ? Font.BOLD : Font.PLAIN));
            setForeground(
                selected
                    ? t.getSelectionForeground()
                    : (column == 2 || field(row, column).isEnabled())
                        ? t.getForeground()
                        : UIManager.getColor("Label.disabledForeground"));
            setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
            return this;
          }
        };
    table.getColumnModel().getColumn(0).setCellRenderer(text);
    table.getColumnModel().getColumn(1).setCellRenderer(text);
    table.getColumnModel().getColumn(2).setCellRenderer(text);
    table.addMouseListener(
        new MouseAdapter() {
          @Override
          public void mouseClicked(MouseEvent event) {
            int row = table.rowAtPoint(event.getPoint());
            if (row >= 0
                && table.columnAtPoint(event.getPoint()) == 3
                && SwingUtilities.isLeftMouseButton(event)) {
              if (table.isEditing() && !table.getCellEditor().stopCellEditing()) return;
              JButton button = buttonAt(row, event.getPoint());
              if (button != null && button.isEnabled()) button.doClick();
            }
          }
        });
    table.getSelectionModel().addListSelectionListener(e -> showDetails());
    table.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_CONTEXT_MENU, 0), "rowActions");
    table
        .getInputMap()
        .put(KeyStroke.getKeyStroke(KeyEvent.VK_F10, InputEvent.SHIFT_DOWN_MASK), "rowActions");
    table
        .getActionMap()
        .put(
            "rowActions",
            new AbstractAction() {
              public void actionPerformed(ActionEvent event) {
                int row = table.getSelectedRow();
                if (row < 0) return;
                if (table.isEditing() && !table.getCellEditor().stopCellEditing()) return;
                JPopupMenu menu = new JPopupMenu();
                for (Component component : rows.get(row).actions().getComponents()) {
                  if (component instanceof JButton button) {
                    JMenuItem item =
                        new JMenuItem(
                            button.getAccessibleContext().getAccessibleName(), button.getIcon());
                    item.setEnabled(button.isEnabled());
                    item.addActionListener(e -> button.doClick());
                    menu.add(item);
                  }
                }
                Rectangle bounds = table.getCellRect(row, 3, true);
                menu.show(table, bounds.x, bounds.y + bounds.height);
              }
            });
    JScrollPane scroll = new JScrollPane(table);
    scroll.setPreferredSize(new Dimension(800, 250));
    add(scroll, BorderLayout.CENTER);
    details.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
    details.setVisible(false);
    add(details, BorderLayout.SOUTH);
  }

  private String currentValue(int row) {
    Row entry = rows.get(row);
    return entry.current().apply(entry.key().getText());
  }

  private JTextField field(int row, int column) {
    return column == 0 ? rows.get(row).key() : rows.get(row).value();
  }

  private JButton buttonAt(int row, Point point) {
    Rectangle bounds = table.getCellRect(row, 3, true);
    JPanel panel = rows.get(row).actions();
    panel.setSize(bounds.width, bounds.height);
    panel.doLayout();
    Component component =
        SwingUtilities.getDeepestComponentAt(panel, point.x - bounds.x, point.y - bounds.y);
    return component instanceof JButton button ? button : null;
  }

  void clearRows() {
    if (table.isEditing()) table.getCellEditor().cancelCellEditing();
    rows.clear();
    editors.clear();
    model.fireTableDataChanged();
    showDetails();
  }

  void addRow(
      JTextField key,
      JTextField value,
      java.util.function.Function<String, String> current,
      JPanel actions,
      JComponent evidence) {
    actions.setLayout(new FlowLayout(FlowLayout.RIGHT, 2, 2));
    for (Component component : actions.getComponents())
      if (component instanceof JButton button) symbolize(button);
    int index = rows.size();
    JButton info = new ViewerButton("");
    info.setIcon(new org.openstreetmap.josm.tools.ImageProvider("info").setSize(16, 16).get());
    info.setPreferredSize(new Dimension(28, 28));
    info.setToolTipText(tr("Details"));
    info.getAccessibleContext().setAccessibleName(tr("Details"));
    info.addActionListener(
        e -> {
          boolean hide = table.getSelectedRow() == index && details.isVisible();
          table.setRowSelectionInterval(index, index);
          showDetails();
          details.setVisible(!hide);
          revalidate();
        });
    actions.add(info);
    rows.add(new Row(key, value, current, actions, evidence));
    model.fireTableRowsInserted(rows.size() - 1, rows.size() - 1);
    if (table.getSelectedRow() < 0) table.setRowSelectionInterval(0, 0);
  }

  private void showDetails() {
    details.removeAll();
    int row = table.getSelectedRow();
    if (row >= 0 && row < rows.size()) details.add(rows.get(row).details());
    details.revalidate();
    details.repaint();
  }

  static void symbolize(JButton button) {
    String label = button.getText();
    if (label == null || label.isEmpty()) return;
    String icon =
        label.equals(tr("Copy"))
            ? "copy"
            : label.equals(tr("Added"))
                ? "misc/green_check"
                : label.equals(tr("Replace…"))
                    ? "dialogs/refresh"
                    : label.equals(tr("Format Opening Hours"))
                        ? "clock"
                        : label.equals(tr("View photo")) ? "dialogs/geoimage" : "dialogs/add";
    button.setIcon(new org.openstreetmap.josm.tools.ImageProvider(icon).setSize(16, 16).get());
    button.setToolTipText(label);
    button.getAccessibleContext().setAccessibleName(label);
    button.setText("");
    button.setPreferredSize(new Dimension(28, 28));
    button.setMargin(new Insets(2, 2, 2, 2));
    if (!Boolean.TRUE.equals(button.getClientProperty("fotoshi.symbolAction"))) {
      button.putClientProperty("fotoshi.symbolAction", true);
      button.addPropertyChangeListener(
          "text",
          e -> {
            if (e.getNewValue() instanceof String value && !value.isEmpty()) symbolize(button);
          });
    }
  }
}
