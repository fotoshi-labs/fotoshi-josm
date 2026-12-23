// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.*;
import org.openstreetmap.josm.data.osm.*;

/** Photo-evidenced review UI; keeps suggestions separate from source OSM and Overture tags. */
final class SuggestedTagsReview implements AutoCloseable {
  private final Component owner;
  private final Supplier<Place> place;
  private final Supplier<DataSet> data;
  private final MappingEdits edits;

  SuggestedTagsReview(
      Component owner, Supplier<Place> place, Supplier<DataSet> data, MappingEdits edits) {
    this.owner = owner;
    this.place = place;
    this.data = data;
    this.edits = edits;
  }

  void refresh() {
    Place p = place.get();
    if (suggestionsDialog != null && suggestionsPlace != p) {
      close();
      suggestionsDialog = null;
      updateSuggestions = () -> {};
    }
    if (suggestionsDialog != null && suggestionsDialog.isVisible()) {
      var current = MappingEdits.target(p, data.get());
      if (current != suggestionTarget
          || !Objects.equals(current == null ? Map.of() : current.getKeys(), suggestionSnapshot))
        updateSuggestions.run();
    }
  }

  private JDialog suggestionsDialog;
  private JScrollPane listScroll;
  private transient Place suggestionsPlace;
  private transient Map<String, String> suggestionSnapshot = Map.of();
  private transient OsmPrimitive suggestionTarget;
  private final java.util.List<JDialog> hoursDialogs = new java.util.ArrayList<>();
  private transient Runnable updateSuggestions = () -> {};
  private transient java.util.function.BiConsumer<Place, String> showEvidence = (p, id) -> {};

  void onEvidence(java.util.function.BiConsumer<Place, String> listener) {
    showEvidence = listener;
  }

  void open() {
    Place p = place.get();
    if (p == null || p.suggestions().items().isEmpty() && !PhotoEvidence.available(p)) return;

    if (suggestionsDialog != null && suggestionsPlace == p) {
      updateSuggestions.run();
      showBounded(suggestionsDialog);
      resetScroll();
      return;
    }
    if (suggestionsDialog != null) suggestionsDialog.dispose();
    JPanel content = new JPanel(new BorderLayout(0, 8));
    JTextArea guidance =
        new JTextArea(
            tr(
                "Possible tags from Fotoshi. Check the photo evidence before adding. Addresses are"
                    + " copy-only; opening hours can be copied or formatted."));
    if (p.suggestions().status().equals("preview_fixture"))
      guidance.setText(
          tr("Preview fixture — not live API suggestions") + "\n" + guidance.getText());
    if (PhotoEvidence.available(p))
      guidance.setText(
          guidance.getText()
              + "\n"
              + tr(
                  "Fotoshi evidence is for review and contribution to OpenStreetMap. Bulk reuse and"
                      + " commercial API access have separate terms.")
              + " https://fto.sh/terms");
    guidance.setLineWrap(true);
    guidance.setWrapStyleWord(true);
    guidance.setEditable(false);
    guidance.setOpaque(false);
    guidance.setColumns(55);
    guidance.setRows(
        (p.suggestions().status().equals("preview_fixture") ? 4 : 3)
            + (PhotoEvidence.available(p) ? 3 : 0));
    guidance.setCaretPosition(0);
    guidance.setMaximumSize(new Dimension(Integer.MAX_VALUE, guidance.getPreferredSize().height));
    guidance.setFocusable(false);
    content.add(guidance, BorderLayout.NORTH);
    SuggestionTable rows = new SuggestionTable();
    JLabel status = new JLabel(" ");
    content.add(status, BorderLayout.SOUTH);
    Map<Integer, String[]> drafts = new HashMap<>();
    Runnable render =
        () -> {
          rows.clearRows();
          OsmPrimitive target = MappingEdits.target(p, data.get());
          suggestionTarget = target;
          suggestionSnapshot = target == null ? Map.of() : Map.copyOf(target.getKeys());
          var observations = PhotoEvidence.observations(p);
          OsmPrimitive evidenceTarget = PhotoEvidence.matches(p, target) ? target : null;
          int index = 0;
          for (var original : p.suggestions().items()) {
            var item = FotoshiSuggestions.forTarget(original, target);
            String[] draft =
                drafts.computeIfAbsent(index++, i -> new String[] {item.key(), item.value()});
            JTextField key = new JTextField(draft[0]), value = new JTextField(draft[1]);
            javax.swing.event.DocumentListener remember =
                new javax.swing.event.DocumentListener() {
                  private void save() {
                    draft[0] = key.getText();
                    draft[1] = value.getText();
                  }

                  public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    save();
                  }

                  public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    save();
                  }

                  public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    save();
                  }
                };
            key.getDocument().addDocumentListener(remember);
            value.getDocument().addDocumentListener(remember);
            JPanel details = new JPanel();
            details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
            Set<String> linked = new HashSet<>();
            for (var evidence : item.evidence()) {
              addPhotoEvidence(details, p, evidence.text(), evidence.photoId());
              linked.add(evidence.photoId());
            }
            boolean hasObservation = false;
            for (var entry : observations.entrySet()) {
              var observation = entry.getKey();
              if (!observation.key().equals(item.key())) continue;
              hasObservation = true;
              for (String photoId : entry.getValue())
                if (linked.add(photoId)) addPhotoEvidence(details, p, observation.label(), photoId);
            }
            observations.keySet().removeIf(observation -> observation.key().equals(item.key()));
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
            JButton copy = new ViewerButton(tr("Copy"));
            copy.addActionListener(
                e -> {
                  Toolkit.getDefaultToolkit()
                      .getSystemClipboard()
                      .setContents(
                          new StringSelection(
                              item.reference() || item.hours()
                                  ? value.getText()
                                  : key.getText() + "=" + value.getText()),
                          null);
                  status.setText(tr("Copied"));
                });
            actions.add(copy);
            if (item.hours()) {
              key.setEditable(false);
              JButton format = new ViewerButton(tr("Format Opening Hours"));
              format.addActionListener(e -> openHours(value.getText()));
              actions.add(format);
            }
            if (item.reference()) {
              key.setEditable(false);
              value.setToolTipText(tr("Reference only"));
            } else if (!item.hours()
                && target != null
                && (!hasObservation || evidenceTarget != null && !target.hasKey(item.key()))) {
              boolean present = draft[1].equals(target.get(draft[0]));
              JButton apply =
                  new ViewerButton(
                      present ? tr("Added") : target.hasKey(draft[0]) ? tr("Replace…") : tr("Add"));
              apply.setEnabled(!present);
              key.setEnabled(!present);
              value.setEnabled(!present);
              apply.addActionListener(
                  e -> {
                    try {
                      String k = key.getText(), v = value.getText();
                      if (k.equals("opening_hours") || k.equals("address") || k.startsWith("addr:"))
                        throw new IllegalArgumentException(
                            tr("Use Copy or the opening-hours formatter for this value."));
                      MappingEdits.validateTags(Map.of(k, v));
                      OsmPrimitive live = MappingEdits.target(p, data.get());
                      String current = suggestionSnapshot.get(k);
                      if (place.get() != p
                          || live != target
                          || !Objects.equals(live.get(k), current))
                        throw new IllegalArgumentException(
                            tr("The OSM object changed. Reopen this dialog to review it."));
                      if (current != null
                          && !current.equals(v)
                          && JOptionPane.showConfirmDialog(
                                  content,
                                  tr("Replace {0}={1} with {2}?", k, current, v),
                                  tr("Replace OSM tag"),
                                  JOptionPane.OK_CANCEL_OPTION)
                              != JOptionPane.OK_OPTION) return;
                      if (place.get() != p
                          || live != MappingEdits.target(p, data.get())
                          || !Objects.equals(live.get(k), current)) return;
                      edits.apply(live, Map.of(k, v), false);
                      renderSuggestionsLater();
                      status.setText(tr("Use JOSM Undo to reverse an edit."));
                    } catch (IllegalArgumentException error) {
                      status.setText(error.getMessage());
                    }
                  });
              actions.add(apply, 0);
            } else if (!item.reference() && !item.hours())
              value.setToolTipText(
                  target == null ? tr("Add this place to OSM first") : tr("Reference only"));
            rows.addRow(key, value, k -> target == null ? null : target.get(k), actions, details);
          }
          var byKey = new LinkedHashMap<String, JPanel>();
          var labels = new LinkedHashMap<String, String>();
          for (var entry : observations.entrySet()) {
            var observation = entry.getKey();
            String current = evidenceTarget == null ? null : evidenceTarget.get(observation.key());
            JPanel details =
                byKey.computeIfAbsent(
                    observation.key(),
                    ignored -> {
                      var panel = new JPanel();
                      panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
                      return panel;
                    });
            labels.merge(
                observation.key(),
                observation.agrees(current) ? tr("Photo evidence") : tr("Review photo"),
                (first, second) -> first.equals(second) ? first : tr("Review photo"));
            for (String photoId : entry.getValue())
              addPhotoEvidence(details, p, observation.label(), photoId);
          }
          byKey.forEach(
              (tag, details) -> {
                JTextField key = new JTextField(tag);
                JTextField value = new JTextField(labels.get(tag));
                key.setEditable(false);
                value.setEditable(false);
                rows.addRow(
                    key,
                    value,
                    k -> evidenceTarget == null ? null : evidenceTarget.get(k),
                    new JPanel(),
                    details);
              });
          rows.revalidate();
          rows.repaint();
        };
    updateSuggestions = render;
    render.run();
    JScrollPane scroll = new JScrollPane(rows);
    listScroll = scroll;
    scroll.setPreferredSize(new Dimension(800, 360));
    content.add(scroll, BorderLayout.CENTER);
    scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    suggestionsDialog =
        new JOptionPane(
                content,
                JOptionPane.PLAIN_MESSAGE,
                JOptionPane.DEFAULT_OPTION,
                null,
                new Object[] {tr("Close")},
                tr("Close"))
            .createDialog(owner, tr("Fotoshi suggestions"));
    suggestionsPlace = p;
    suggestionsDialog.setModal(false);
    showBounded(suggestionsDialog);
    resetScroll();
  }

  private void addPhotoEvidence(JPanel details, Place p, String message, String id) {
    JPanel proof = new JPanel(new BorderLayout(6, 0));
    JTextArea text = new JTextArea(message);
    text.setLineWrap(true);
    text.setWrapStyleWord(true);
    text.setEditable(false);
    text.setOpaque(false);
    proof.add(text);
    JButton photo = new ViewerButton(tr("View photo"));
    photo.addActionListener(
        e -> {
          suggestionsDialog.setVisible(false);
          showEvidence.accept(p, id);
        });
    proof.add(photo, BorderLayout.EAST);
    details.add(proof);
  }

  private void resetScroll() {
    SwingUtilities.invokeLater(
        () -> {
          if (suggestionsDialog != null && suggestionsDialog.isShowing() && listScroll != null) {
            var close = suggestionsDialog.getRootPane().getDefaultButton();
            if (close != null) close.requestFocusInWindow();
            listScroll.getViewport().setViewPosition(new Point(0, 0));
          }
        });
  }

  private void renderSuggestionsLater() {
    updateSuggestions.run();
    refresh();
  }

  private void openHours(String value) {
    OcrTextPanel helper = new OcrTextPanel(value, false);
    JDialog dialog =
        new JOptionPane(helper, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION)
            .createDialog(owner, tr("Format Opening Hours"));
    dialog.setModal(false);
    dialog.addWindowListener(
        new java.awt.event.WindowAdapter() {
          @Override
          public void windowClosed(java.awt.event.WindowEvent e) {
            helper.close();
            hoursDialogs.remove(dialog);
          }
        });
    hoursDialogs.add(dialog);
    dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    showBounded(dialog);
  }

  private static void showBounded(JDialog dialog) {
    Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    dialog.setSize(
        Math.min(dialog.getPreferredSize().width, screen.width - 32),
        Math.min(dialog.getPreferredSize().height, screen.height - 32));
    dialog.setLocation(
        screen.x + (screen.width - dialog.getWidth()) / 2,
        screen.y + (screen.height - dialog.getHeight()) / 2);
    dialog.setVisible(true);
  }

  void hide() {
    if (suggestionsDialog != null) suggestionsDialog.setVisible(false);
  }

  @Override
  public void close() {
    if (suggestionsDialog != null) suggestionsDialog.dispose();
    suggestionsDialog = null;
    for (JDialog dialog : List.copyOf(hoursDialogs)) dialog.dispose();
    hoursDialogs.clear();
    updateSuggestions = () -> {};
  }
}
