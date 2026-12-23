// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.plaf.basic.BasicHTML;

/** Keeps service metadata and editable tags from becoming Swing HTML. */
final class PlainText {
  private PlainText() {}

  static JLabel label() {
    JLabel label = new JLabel();
    label.putClientProperty("html.disable", true);
    return label;
  }

  static String tooltip(String text) {
    if (text == null || !BasicHTML.isHTMLString(text)) return text;
    return "<html>"
        + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        + "</html>";
  }

  static JTextArea message(String text) {
    JTextArea area = new JTextArea(text);
    area.setEditable(false);
    area.setOpaque(false);
    area.setFont(javax.swing.UIManager.getFont("Label.font"));
    return area;
  }
}
