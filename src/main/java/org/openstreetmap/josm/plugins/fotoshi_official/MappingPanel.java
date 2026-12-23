// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.*;
import java.util.function.Supplier;
import javax.swing.*;
import org.openstreetmap.josm.actions.UploadAction;
import org.openstreetmap.josm.actions.mapmode.DrawAction;
import org.openstreetmap.josm.actions.mapmode.SelectAction;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.tagging.presets.TaggingPresetType;

/**
 * Photos stay visible while reference tags are reviewed; each write is an explicit JOSM command.
 */
final class MappingPanel extends JPanel implements AutoCloseable {
  private static final long serialVersionUID = 1L;
  private final transient Supplier<Place> place;
  private final transient Supplier<Photo> photo;
  private final transient MappingEdits edits = new MappingEdits();
  private final JButton add = new PrimaryButton("+ " + tr("Add place to OSM…")),
      attach = new ViewerButton("+ fotoshi=*"),
      link = new ViewerButton("+ ref:fotoshi=*"),
      survey = new ViewerButton("+ survey:date=*"),
      overture = new ViewerButton(tr("Overture tags")),
      fotoshi = new ViewerButton(tr("Fotoshi suggestions"));
  private final javax.swing.Timer refreshTimer;
  private final transient SuggestedTagsReview suggestions;
  private transient Drawing drawing;

  private record Drawing(
      Place place,
      Photo photo,
      DataSet data,
      Set<Way> existing,
      boolean area,
      Map<String, String> tags) {}

  private JDialog attributesDialog;
  private transient Place popupPlace;
  private transient OsmPrimitive popupTarget;
  private transient Map<String, String> popupTags = Map.of();
  private transient Runnable refreshPopup = () -> {};

  MappingPanel(Supplier<Place> place, Supplier<Photo> photo) {
    super(new BorderLayout());
    this.place = place;
    this.photo = photo;
    suggestions = new SuggestedTagsReview(this, place, this::data, edits);
    JPanel rows = new JPanel(new BorderLayout(0, 6));
    rows.add(new ViewerActions(2, fotoshi, overture), BorderLayout.NORTH);
    rows.add(new ViewerActions(3, add, attach, link, survey), BorderLayout.CENTER);
    add(rows);
    add.addActionListener(e -> safely(this::addPlace));
    attach.addActionListener(e -> safely(() -> attachReference("fotoshi")));
    link.addActionListener(e -> safely(() -> attachReference("ref:fotoshi")));
    survey.addActionListener(e -> safely(this::setSurveyDate));
    overture.addActionListener(e -> attributes());
    fotoshi.addActionListener(
        e -> {
          if (attributesDialog != null) attributesDialog.setVisible(false);
          suggestions.open();
        });
    UploadAction.registerUploadHook(edits);
    refreshTimer =
        new javax.swing.Timer(
            300,
            e -> {
              if (isShowing()) refresh();
            });
    refreshTimer.start();
    refresh();
  }

  private DataSet data() {
    return MainApplication.getLayerManager().getEditDataSet();
  }

  private void safely(Runnable action) {
    try {
      action.run();
    } catch (IllegalArgumentException error) {
      JOptionPane.showMessageDialog(
          this, error.getMessage(), tr("Fotoshi"), JOptionPane.INFORMATION_MESSAGE);
    }
    refresh();
  }

  private void attachReference(String key) {
    Place selectedPlace = place.get();
    Photo selectedPhoto = photo.get();
    DataSet selectedData = data();
    OsmPrimitive target = MappingEdits.target(selectedPlace, selectedData);
    if (target == null || key.equals("fotoshi") && selectedPhoto == null) return;
    String id = key.equals("fotoshi") ? selectedPhoto.id() : selectedPlace.fid();
    if (MappingEdits.hasId(target, key, id)) return;
    String previous = target.get(key);
    if (key.equals("fotoshi") && MappingEdits.photoConflict(target, id)) {
      showPhotoConflict(target, id);
      return;
    }
    boolean replace = false;
    if (previous != null && !previous.isBlank()) {
      JTextArea summary =
          new JTextArea(
              tr(
                  "This OSM object already has {0}={1}.\nNew reference: {0}={2}",
                  key, previous, id));
      summary.setEditable(false);
      summary.setLineWrap(true);
      summary.setWrapStyleWord(true);
      summary.setColumns(45);
      summary.setRows(4);
      summary.setOpaque(false);
      Object[] choices = {tr("Overwrite"), tr("Add to list"), tr("Cancel")};
      int choice =
          JOptionPane.showOptionDialog(
              this,
              summary,
              tr("Existing reference tag"),
              JOptionPane.DEFAULT_OPTION,
              JOptionPane.QUESTION_MESSAGE,
              null,
              choices,
              choices[2]);
      if (choice < 0 || choice == 2) return;
      replace = choice == 0;
    }
    if (place.get() != selectedPlace
        || data() != selectedData
        || key.equals("fotoshi") && photo.get() != selectedPhoto)
      throw new IllegalArgumentException(tr("The selection changed. Review the reference again."));
    edits.attach(selectedPlace, selectedPhoto, selectedData, key, target, previous, replace);
  }

  private void setSurveyDate() {
    Place selectedPlace = place.get();
    Photo selectedPhoto = photo.get();
    DataSet selectedData = data();
    OsmPrimitive target = MappingEdits.target(selectedPlace, selectedData);
    if (target == null) return;
    String previous = target.get("survey:date");
    if (!MappingEdits.canSetSurveyDate(selectedPhoto, previous)) return;
    String proposed = selectedPhoto.surveyDate();
    if (previous != null
        && !previous.isBlank()
        && JOptionPane.showConfirmDialog(
                this,
                PlainText.message("survey:date=" + previous + " → " + proposed),
                tr("Replace OSM tag"),
                JOptionPane.OK_CANCEL_OPTION)
            != JOptionPane.OK_OPTION) return;
    if (place.get() != selectedPlace || photo.get() != selectedPhoto || data() != selectedData)
      throw new IllegalArgumentException(tr("The selection changed. Review the reference again."));
    edits.setSurveyDate(selectedPlace, selectedPhoto, selectedData, target, previous);
  }

  private void showPhotoConflict(OsmPrimitive target, String id) {
    JPanel content = new JPanel(new BorderLayout(0, 8));
    JTextArea warning = new JTextArea(MappingEdits.photoConflictMessage());
    warning.setEditable(false);
    warning.setLineWrap(true);
    warning.setWrapStyleWord(true);
    warning.setOpaque(false);
    warning.setColumns(55);
    warning.setRows(3);
    content.add(warning, BorderLayout.NORTH);
    JPanel values = new JPanel(new GridLayout(2, 1, 0, 4));
    JTextField current = new JTextField("fotoshi=" + target.get("fotoshi"));
    current.setEditable(false);
    values.add(current);
    JPanel proposed = new JPanel(new BorderLayout(8, 0));
    JTextField reference = new JTextField(id);
    reference.setEditable(false);
    proposed.add(reference);
    JButton copy = new ViewerButton(tr("Copy"));
    copy.addActionListener(
        e ->
            Toolkit.getDefaultToolkit()
                .getSystemClipboard()
                .setContents(new StringSelection(id), null));
    proposed.add(copy, BorderLayout.EAST);
    values.add(proposed);
    content.add(values);
    JOptionPane pane =
        new JOptionPane(
            content,
            JOptionPane.WARNING_MESSAGE,
            JOptionPane.DEFAULT_OPTION,
            null,
            new Object[] {tr("Close")},
            tr("Close"));
    JDialog dialog = pane.createDialog(this, tr("Existing reference tag"));
    dialog.setVisible(true);
    dialog.dispose();
  }

  private transient java.util.function.Consumer<OsmPrimitive> onRefresh = target -> {};

  void onRefresh(java.util.function.Consumer<OsmPrimitive> listener) {
    onRefresh = listener;
  }

  void refresh() {
    Place p = place.get();
    suggestions.refresh();
    if (attributesDialog != null && popupPlace != p) {
      attributesDialog.dispose();
      attributesDialog = null;
      popupPlace = null;
    }
    Photo image = photo.get();
    OsmPrimitive target = MappingEdits.target(p, data());
    onRefresh.accept(target);
    if (drawing != null
        && (drawing.place() != p
            || drawing.data() != data()
            || !Objects.equals(drawing.photo(), image)
            || target != null)) drawing = null;
    add.setText(drawing == null ? "+ " + tr("Add place to OSM…") : tr("Review drawn object…"));
    add.setVisible(p != null && target == null && p.osmId().isBlank());
    add.setEnabled(p != null && MappingEdits.editable(data()));
    attach.setVisible(p != null && (!p.osmId().isBlank() || target != null));
    link.setVisible(attach.isVisible());
    survey.setVisible(attach.isVisible());
    survey.setEnabled(
        target != null && MappingEdits.canSetSurveyDate(image, target.get("survey:date")));
    survey.setToolTipText(
        target == null
            ? tr("Load the linked OSM object into an editable data layer first.")
            : image == null || image.surveyDate().isEmpty()
                ? tr("Capture date unknown")
                : "survey:date="
                    + image.surveyDate()
                    + (target.hasKey("survey:date")
                        ? " (" + tr("Current") + ": " + target.get("survey:date") + ")"
                        : ""));
    attach.setEnabled(
        target != null && image != null && !MappingEdits.hasId(target, "fotoshi", image.id()));
    link.setEnabled(target != null && !MappingEdits.hasId(target, "ref:fotoshi", p.fid()));
    attach.setToolTipText(
        target == null
            ? tr("Load the linked OSM object into an editable data layer first.")
            : tr("Link this photo to OSM {0}", target.getPrimitiveId())
                + " · fotoshi="
                + (image == null ? "" : image.id()));
    link.setToolTipText(
        target == null
            ? tr("Load the linked OSM object into an editable data layer first.")
            : tr("Link this place to OSM {0}", target.getPrimitiveId())
                + " · ref:fotoshi="
                + p.fid());
    fotoshi.setVisible(p != null);
    fotoshi.setEnabled(
        p != null && (!p.suggestions().items().isEmpty() || PhotoEvidence.available(p)));
    fotoshi.setToolTipText(
        p == null
            ? ""
            : p.suggestions().items().isEmpty() && !PhotoEvidence.available(p)
                ? tr("No photo-backed Fotoshi suggestions available for this gallery page")
                : tr("Review photo-backed suggestions; no tags are applied automatically"));
    overture.setVisible(p != null);
    overture.setEnabled(p != null && !p.overture().suggestions(p.overtureId()).isEmpty());
    if (attributesDialog != null && attributesDialog.isVisible()) {
      OsmPrimitive live = MappingEdits.target(p, data());
      if (live != popupTarget
          || !Objects.equals(live == null ? Map.of() : live.getKeys(), popupTags))
        refreshPopup.run();
    }
    revalidate();
  }

  private void addPlace() {
    if (drawing != null) {
      finishDrawing();
      return;
    }
    addPlace(null);
  }

  private void addPlace(Way drawn) {
    Place p = place.get();
    Photo image = photo.get();
    DataSet data = data();
    if (p == null || !MappingEdits.editable(data)) return;
    Set<OsmPrimitive> selectedObjects = new LinkedHashSet<>(data.getSelected());
    JComboBox<Object> target = new JComboBox<>();
    String point = tr("Create a new point at the place");
    String line = tr("Draw line");
    String area = tr("Draw area");
    String choose = tr("Select an existing object that matches this preset.");
    target.setRenderer(
        new DefaultListCellRenderer() {
          @Override
          public Component getListCellRendererComponent(
              JList<?> list, Object value, int index, boolean selected, boolean focus) {
            Object label = value;
            if (value instanceof OsmPrimitive primitive) {
              String name = primitive.getName();
              if (name == null || name.isBlank())
                name =
                    primitive.getInterestingTags().entrySet().stream()
                        .findFirst()
                        .map(tag -> tag.getKey() + "=" + tag.getValue())
                        .orElse(tr("Unnamed object"));
              label =
                  selectedObjects.contains(primitive)
                      ? tr("Use selected object: {0} — {1}", name, primitive.getPrimitiveId())
                      : tr("Use existing {0}: {1}", primitive.getPrimitiveId(), name);
            }
            putClientProperty("html.disable", true);
            return super.getListCellRendererComponent(list, label, index, selected, focus);
          }
        });
    TagReviewTable values =
        new TagReviewTable(
            drawn == null
                ? MappingEdits.reviewGroups(p, image)
                : java.util.List.of(drawing.tags()));
    if (drawn == null) {
      values.suggestions(p.suggestions());
      if (image != null && !image.surveyDate().isEmpty()) values.surveyDate(image.surveyDate());
    }
    JPanel review = new JPanel(new BorderLayout(0, 8));
    review.add(
        new JLabel(tr("Review checked tags. Fotoshi photo suggestions start unchecked.")),
        BorderLayout.NORTH);
    review.add(new JScrollPane(values));
    JPanel controls = new JPanel(new BorderLayout(0, 4));
    JButton addTag = new JButton(tr("Add tag"));
    addTag.addActionListener(e -> values.addTag());
    controls.add(addTag, BorderLayout.NORTH);
    controls.add(target);
    review.add(controls, BorderLayout.SOUTH);
    review.setPreferredSize(new Dimension(660, 350));
    target.addActionListener(
        e ->
            values.target(
                target.getSelectedItem() instanceof OsmPrimitive primitive ? primitive : null));
    Runnable updateTargets =
        () -> {
          if (drawn != null) {
            if (target.getItemCount() == 0) target.addItem(drawn);
            target.setEnabled(false);
            return;
          }
          Map<String, String> tags;
          try {
            tags = values.values();
          } catch (IllegalArgumentException error) {
            return;
          }
          Object previous = target.getSelectedItem();
          target.removeAllItems();
          if (MappingEdits.supports(tags, TaggingPresetType.NODE)) target.addItem(point);
          if (MappingEdits.supports(tags, TaggingPresetType.WAY)) target.addItem(line);
          if (MappingEdits.supports(tags, TaggingPresetType.CLOSEDWAY)) target.addItem(area);
          if (target.getItemCount() == 0) target.addItem(choose);
          // Creation or an explicit selection prompt always precedes existing objects.
          selectedObjects.stream()
              .filter(OsmPrimitive::isUsable)
              .filter(object -> MappingEdits.supports(tags, TaggingPresetType.forPrimitive(object)))
              .forEach(target::addItem);
          MappingEdits.nearby(p, data, tags).stream()
              .filter(object -> !selectedObjects.contains(object))
              .forEach(target::addItem);
          for (int i = 0; i < target.getItemCount(); i++)
            if (Objects.equals(previous, target.getItemAt(i))) target.setSelectedIndex(i);
        };
    updateTargets.run();
    values
        .getModel()
        .addTableModelListener(
            event -> {
              if (event.getColumn() >= 0 && event.getColumn() < 3
                  || event.getType() == javax.swing.event.TableModelEvent.INSERT)
                SwingUtilities.invokeLater(updateTargets);
            });
    while (confirmReview(review) == JOptionPane.OK_OPTION) {
      if (data != data() || p != place.get() || !Objects.equals(image, photo.get())) return;
      try {
        Map<String, String> tags = values.values();
        Object selected = target.getSelectedItem();
        if (line.equals(selected) || area.equals(selected)) {
          boolean closed = area.equals(selected);
          if (!MappingEdits.supports(
              tags, closed ? TaggingPresetType.CLOSEDWAY : TaggingPresetType.WAY))
            throw new IllegalArgumentException(tr("Review the tags before adding."));
          startDrawing(p, image, data, closed, tags);
          return;
        }
        if (choose.equals(selected)) throw new IllegalArgumentException(choose);
        if (selected instanceof OsmPrimitive existing) {
          if (!existing.isUsable()
              || existing.getDataSet() != data
              || !MappingEdits.supports(tags, TaggingPresetType.forPrimitive(existing)))
            throw new IllegalArgumentException(tr("Review the tags before adding."));
          if (!existing.getKeys().equals(values.previous()))
            throw new IllegalArgumentException(
                tr("The OSM object changed. Reopen this dialog to review it."));
          if (image != null
              && Objects.equals(tags.get("survey:date"), image.surveyDate())
              && !MappingEdits.canSetSurveyDate(image, existing.get("survey:date")))
            throw new IllegalArgumentException(tr("Keep the existing survey date."));
          if (tags.isEmpty()) throw new IllegalArgumentException(tr("Select at least one tag."));
          if (tags.containsKey("fotoshi")
              && MappingEdits.photoConflict(existing, tags.get("fotoshi"))) {
            showPhotoConflict(existing, tags.get("fotoshi"));
            continue;
          }
          String conflicts =
              tags.entrySet().stream()
                  .filter(
                      e ->
                          existing.hasKey(e.getKey())
                              && !existing.get(e.getKey()).equals(e.getValue())
                              && !Set.of("fotoshi", "ref:fotoshi").contains(e.getKey()))
                  .map(e -> e.getKey() + "=" + existing.get(e.getKey()) + " → " + e.getValue())
                  .collect(java.util.stream.Collectors.joining("\n"));
          if (!conflicts.isEmpty()
              && JOptionPane.showConfirmDialog(
                      this,
                      PlainText.message(conflicts),
                      tr("Replace OSM tag"),
                      JOptionPane.OK_CANCEL_OPTION)
                  != JOptionPane.OK_OPTION) continue;
          if (!existing.getKeys().equals(values.previous()))
            throw new IllegalArgumentException(
                tr("The OSM object changed. Reopen this dialog to review it."));
          edits.addToExisting(p, data, existing, tags);
        } else edits.create(p, image, data, tags);
        MainApplication.getMap().mapView.repaint();
        return;
      } catch (IllegalArgumentException error) {
        JOptionPane.showMessageDialog(
            this, error.getMessage(), tr("Add to map"), JOptionPane.INFORMATION_MESSAGE);
      }
    }
  }

  private void startDrawing(
      Place p, Photo image, DataSet data, boolean area, Map<String, String> tags) {
    if (p != place.get() || data != data() || !MappingEdits.editable(data)) return;
    var map = MainApplication.getMap();
    if (map == null) return;
    for (var button : map.allMapModeButtons) {
      if (!(button.getAction() instanceof DrawAction draw)) continue;
      Set<Way> existing = Set.copyOf(data.getWays());
      data.clearSelection();
      if (!map.selectMapMode(draw)) return;
      drawing = new Drawing(p, image, data, existing, area, tags);
      refresh();
      MainApplication.getMainFrame().toFront();
      map.mapView.requestFocusInWindow();
      return;
    }
  }

  private void finishDrawing() {
    Drawing pending = drawing;
    if (pending.place() != place.get()
        || pending.data() != data()
        || !Objects.equals(pending.photo(), photo.get())
        || !MappingEdits.editable(pending.data())) {
      drawing = null;
      refresh();
      return;
    }
    var selected = pending.data().getSelected();
    Way way =
        selected.size() == 1 && selected.iterator().next() instanceof Way selectedWay
            ? selectedWay
            : null;
    if (way == null
        || !way.isNew()
        || !way.isUsable()
        || pending.existing().contains(way)
        || way.isClosed() != pending.area()
        || way.getNodes().stream().distinct().count() < (pending.area() ? 3 : 2)
        || !MappingEdits.supports(pending.tags(), TaggingPresetType.forPrimitive(way))) {
      String keepDrawing = tr("Keep drawing");
      String cancel = tr("Cancel");
      int choice =
          JOptionPane.showOptionDialog(
              this,
              pending.area()
                  ? tr("Close the area and select its outline.")
                  : tr("Finish and select the new line."),
              tr("Review drawn object…"),
              JOptionPane.DEFAULT_OPTION,
              JOptionPane.INFORMATION_MESSAGE,
              null,
              new Object[] {keepDrawing, cancel},
              keepDrawing);
      if (choice == 1) {
        drawing = null;
        refresh();
      }
      return;
    }
    var map = MainApplication.getMap();
    if (map != null)
      for (var button : map.allMapModeButtons)
        if (button.getAction() instanceof SelectAction select) {
          map.selectMapMode(select);
          break;
        }
    addPlace(way);
    if (MappingEdits.target(pending.place(), pending.data()) != null) drawing = null;
    refresh();
  }

  private int confirmReview(JComponent review) {
    JOptionPane pane =
        new JOptionPane(review, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION);
    JDialog dialog = pane.createDialog(this, tr("Add to map"));
    Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    dialog.setSize(
        Math.min(dialog.getPreferredSize().width, screen.width - 32),
        Math.min(dialog.getPreferredSize().height, screen.height - 32));
    dialog.setLocation(
        screen.x + (screen.width - dialog.getWidth()) / 2,
        screen.y + (screen.height - dialog.getHeight()) / 2);
    dialog.setVisible(true);
    dialog.dispose();
    return pane.getValue() instanceof Integer choice ? choice : JOptionPane.CANCEL_OPTION;
  }

  void onEvidence(java.util.function.BiConsumer<Place, String> listener) {
    suggestions.onEvidence(listener);
  }

  static final class ReferenceRows extends JPanel implements Scrollable {
    private static final long serialVersionUID = 1L;

    @Override
    public Dimension getPreferredScrollableViewportSize() {
      return new Dimension(620, 350);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
      return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
      return false;
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle r, int axis, int direction) {
      return 24;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle r, int axis, int direction) {
      return Math.max(24, r.height - 24);
    }
  }

  private void attributes() {
    suggestions.hide();
    Place p = place.get();
    if (p == null) return;
    JPanel rows = new ReferenceRows();
    rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
    JTextArea guidance = new JTextArea();
    guidance.setLineWrap(true);
    guidance.setWrapStyleWord(true);
    guidance.setEditable(false);
    guidance.setOpaque(false);
    guidance.setColumns(45);
    guidance.setRows(3);
    rows.add(guidance);
    if (!p.overture().available())
      rows.add(new JLabel(tr("Full Overture attributes are not available from this API yet.")));
    SuggestionTable values = new SuggestionTable();
    rows.add(values);
    JLabel status = new JLabel(" ");
    rows.add(status);
    Map<String, String[]> drafts = new HashMap<>();
    Runnable render =
        () -> {
          values.clearRows();
          OsmPrimitive object = MappingEdits.target(p, data());
          popupTarget = object;
          popupTags = object == null ? Map.of() : Map.copyOf(object.getKeys());
          guidance.setText(
              object == null
                  ? tr("Reference only. Add this place to OSM to apply attributes.")
                  : tr(
                      "Review suggestions for OSM {0}. Existing values are shown before"
                          + " replacement.",
                      object.getPrimitiveId()));
          p.overture()
              .suggestions(p.overtureId())
              .forEach(
                  (key, value) -> {
                    String[] draft = drafts.computeIfAbsent(key, k -> new String[] {key, value});
                    JTextField keyInput = new JTextField(draft[0]),
                        valueInput = new JTextField(draft[1]);
                    javax.swing.event.DocumentListener remember =
                        new javax.swing.event.DocumentListener() {
                          private void save() {
                            draft[0] = keyInput.getText();
                            draft[1] = valueInput.getText();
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
                    keyInput.getDocument().addDocumentListener(remember);
                    valueInput.getDocument().addDocumentListener(remember);
                    JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
                    JButton copy = new ViewerButton(tr("Copy"));
                    copy.addActionListener(
                        e -> {
                          Toolkit.getDefaultToolkit()
                              .getSystemClipboard()
                              .setContents(
                                  new StringSelection(
                                      keyInput.getText() + "=" + valueInput.getText()),
                                  null);
                          status.setText(tr("Copied"));
                        });
                    actions.add(copy);
                    JLabel currentLabel = PlainText.label();
                    if (object != null) {
                      JButton apply = new ViewerButton(tr("Add"));
                      Runnable update =
                          () -> {
                            String current = object.get(keyInput.getText());
                            boolean added = valueInput.getText().equals(current);
                            apply.setText(
                                added ? tr("Added") : current == null ? tr("Add") : tr("Replace…"));
                            apply.setEnabled(!added);
                            currentLabel.setText(
                                current != null && !added ? tr("Current: {0}", current) : "");
                            if (current != null)
                              valueInput.setToolTipText(tr("Current: {0}", current));
                          };
                      javax.swing.event.DocumentListener changes =
                          new javax.swing.event.DocumentListener() {
                            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                              update.run();
                            }

                            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                              update.run();
                            }

                            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                              update.run();
                            }
                          };
                      keyInput.getDocument().addDocumentListener(changes);
                      valueInput.getDocument().addDocumentListener(changes);
                      update.run();
                      boolean already = valueInput.getText().equals(object.get(keyInput.getText()));
                      keyInput.setEnabled(!already);
                      valueInput.setEnabled(!already);
                      apply.addActionListener(
                          e -> {
                            String editedKey = keyInput.getText(),
                                editedValue = valueInput.getText();
                            OsmPrimitive live = MappingEdits.target(p, data());
                            String current = popupTags.get(editedKey);
                            if (place.get() != p
                                || live != object
                                || !Objects.equals(live.get(editedKey), current)) {
                              status.setText(
                                  tr("The OSM object changed. Reopen this dialog to review it."));
                              return;
                            }
                            try {
                              Map<String, String> reviewed = Map.of(editedKey, editedValue);
                              MappingEdits.validateTags(reviewed);
                              if (current != null
                                  && !current.equals(editedValue)
                                  && JOptionPane.showConfirmDialog(
                                          rows,
                                          tr(
                                              "Replace {0}={1} with {2}?",
                                              editedKey, current, editedValue),
                                          tr("Replace OSM tag"),
                                          JOptionPane.OK_CANCEL_OPTION)
                                      != JOptionPane.OK_OPTION) return;
                              if (live != MappingEdits.target(p, data())
                                  || !Objects.equals(live.get(editedKey), current)) {
                                status.setText(
                                    tr("The OSM object changed. Reopen this dialog to review it."));
                                return;
                              }
                              edits.apply(live, reviewed, true);
                              status.setText(tr("Use JOSM Undo to reverse an edit."));
                              refreshPopup.run();
                              refresh();
                            } catch (IllegalArgumentException error) {
                              status.setText(error.getMessage());
                            }
                          });
                      actions.add(apply, 0);
                    }
                    values.addRow(
                        keyInput,
                        valueInput,
                        k -> object == null ? null : object.get(k),
                        actions,
                        currentLabel);
                  });
          for (String address : p.overture().addresses()) {
            JTextField addressKey = new JTextField("address"),
                addressValue = new JTextField(address);
            addressKey.setEditable(false);
            addressValue.setToolTipText(tr("Reference only"));
            JPanel actions = new JPanel();
            JButton copy = new ViewerButton(tr("Copy"));
            copy.addActionListener(
                e ->
                    Toolkit.getDefaultToolkit()
                        .getSystemClipboard()
                        .setContents(new StringSelection(addressValue.getText()), null));
            actions.add(copy);
            values.addRow(
                addressKey, addressValue, k -> null, actions, new JLabel(tr("Reference only")));
          }
        };
    refreshPopup = render;
    render.run();
    JScrollPane scroll = new JScrollPane(rows);
    scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    scroll.setPreferredSize(new Dimension(800, 350));
    JOptionPane pane =
        new JOptionPane(
            scroll,
            JOptionPane.PLAIN_MESSAGE,
            JOptionPane.DEFAULT_OPTION,
            null,
            new Object[] {tr("Close")},
            tr("Close"));
    if (attributesDialog != null) attributesDialog.dispose();
    JDialog dialog = pane.createDialog(this, tr("Overture attributes"));
    attributesDialog = dialog;
    popupPlace = p;
    dialog.setModal(false);
    Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    dialog.setSize(Math.min(850, screen.width - 32), Math.min(470, screen.height - 32));
    dialog.setLocation(
        screen.x + (screen.width - dialog.getWidth()) / 2,
        screen.y + (screen.height - dialog.getHeight()) / 2);
    dialog.setVisible(true);
  }

  @Override
  public void close() {
    refreshTimer.stop();
    suggestions.close();
    if (attributesDialog != null) {
      attributesDialog.dispose();
      attributesDialog = null;
    }
    refreshPopup = () -> {};
    popupTarget = null;
    popupTags = Map.of();
    UploadAction.unregisterUploadHook(edits);
  }
}
