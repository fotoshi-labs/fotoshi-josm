// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import javax.swing.*;
import javax.swing.text.*;

/** A bold category followed by quieter, selectable preset-defining tags. No HTML interpretation. */
final class PresetLabel extends JTextPane {
  private static final long serialVersionUID = 1L;

  PresetLabel() {
    setEditable(false);
    setOpaque(false);
    setMargin(new Insets(0, 0, 0, 0));
    Font font = UIManager.getFont("Label.font");
    setFont(font.deriveFont(Font.PLAIN));
  }

  @Override
  public Dimension getMaximumSize() {
    return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
  }

  void place(Place place) {
    place(place, "");
  }

  void place(Place place, String identities) {
    String label = place.presetLabel() + (identities.isBlank() ? "" : "  · " + identities);
    setText(label);
    SimpleAttributeSet normal = new SimpleAttributeSet();
    StyleConstants.setBold(normal, false);
    Color foreground = UIManager.getColor("Label.foreground");
    Color background = UIManager.getColor("Panel.background");
    if (foreground == null) foreground = Color.DARK_GRAY;
    if (background == null) background = Color.WHITE;
    Color quieter =
        new Color(
            (foreground.getRed() * 3 + background.getRed()) / 4,
            (foreground.getGreen() * 3 + background.getGreen()) / 4,
            (foreground.getBlue() * 3 + background.getBlue()) / 4);
    StyleConstants.setForeground(normal, quieter);
    getStyledDocument().setCharacterAttributes(0, label.length(), normal, true);
    SimpleAttributeSet category = new SimpleAttributeSet();
    StyleConstants.setBold(category, true);
    StyleConstants.setForeground(category, foreground);
    getStyledDocument().setCharacterAttributes(0, place.category().length(), category, true);
    if (!identities.isBlank()) {
      SimpleAttributeSet references = new SimpleAttributeSet(normal);
      StyleConstants.setFontSize(references, Math.max(10, getFont().getSize() - 1));
      getStyledDocument()
          .setCharacterAttributes(
              label.length() - identities.length(), identities.length(), references, true);
    }
    setCaretPosition(0);
  }
}
