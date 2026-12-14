// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.GridLayout;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.swing.*;
import org.openstreetmap.josm.actions.mapmode.DrawAction;
import org.openstreetmap.josm.actions.mapmode.SelectAction;
import org.openstreetmap.josm.command.*;
import org.openstreetmap.josm.data.UndoRedoHandler;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.tagging.presets.*;

final class AddPlaceAction {
  private final Supplier<Place> place;
  private final Supplier<Photo> photo;
  private final BooleanSupplier loaded;
  private final JButton button = new JButton(tr("Add place to OSM…"));
  private Drawing drawing;

  private record Drawing(Place place, Photo photo, DataSet data, Set<Way> before, boolean area) {}

  AddPlaceAction(Supplier<Place> place, Supplier<Photo> photo, BooleanSupplier loaded) {
    this.place = place;
    this.photo = photo;
    this.loaded = loaded;
    button.addActionListener(e -> add());
    refresh();
  }

  JButton button() {
    return button;
  }

  void refresh() {
    var p = place.get();
    if (drawing != null && (drawing.place() != p || !Objects.equals(drawing.photo(), photo.get())))
      drawing = null;
    button.setVisible(loaded.getAsBoolean() && p != null && p.osmId().isBlank());
    button.setText(drawing == null ? tr("Add place to OSM…") : tr("Review drawn object…"));
  }

  private static DataSet editData() {
    return MainApplication.getLayerManager().getEditDataSet();
  }

  static boolean supports(Place p, TaggingPresetType type) {
    var presets = TaggingPresets.getMatchingPresets(null, p.presetTags(), false);
    return presets.isEmpty()
        || presets.stream().anyMatch(preset -> preset.typeMatches(Set.of(type)));
  }

  private void add() {
    var p = place.get();
    var image = photo.get();
    var data = editData();
    if (!loaded.getAsBoolean()
        || p == null
        || !p.osmId().isBlank()
        || data == null
        || data.isLocked()) return;
    if (alreadyLinked(p, data)) {
      JOptionPane.showMessageDialog(
          button, tr("This Fotoshi place is already linked in this layer."));
      return;
    }
    if (drawing != null) {
      finishDrawing(p, data);
      return;
    }
    var selected = data.getSelected();
    var target = selected.size() == 1 ? selected.iterator().next() : null;
    var options = new LinkedHashMap<String, Runnable>();
    if (target != null && target.isUsable() && supports(p, TaggingPresetType.forPrimitive(target)))
      options.put(tr("Use selected object"), () -> review(p, image, data, target, false));
    if (supports(p, TaggingPresetType.NODE))
      options.put(tr("Create point"), () -> review(p, image, data, new Node(p.location()), true));
    if (supports(p, TaggingPresetType.WAY))
      options.put(tr("Draw line"), () -> startDrawing(p, image, data, false));
    if (supports(p, TaggingPresetType.CLOSEDWAY))
      options.put(tr("Draw area"), () -> startDrawing(p, image, data, true));
    if (options.isEmpty()) {
      JOptionPane.showMessageDialog(
          button, tr("Select an existing object that matches this preset."));
      return;
    }
    String cancel = tr("Cancel");
    options.put(cancel, () -> {});
    Object[] labels = options.keySet().toArray();
    int choice =
        JOptionPane.showOptionDialog(
            button,
            tr("Choose how to add this place to OpenStreetMap."),
            button.getText(),
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.PLAIN_MESSAGE,
            null,
            labels,
            labels[0]);
    if (choice >= 0 && p == place.get() && data == editData() && !data.isLocked())
      options.get(labels[choice]).run();
  }

  private static boolean alreadyLinked(Place place, DataSet data) {
    return data.allPrimitives().stream()
        .filter(OsmPrimitive::isUsable)
        .map(object -> object.get("ref:fotoshi"))
        .filter(Objects::nonNull)
        .flatMap(value -> Arrays.stream(value.split(";")))
        .map(String::strip)
        .anyMatch(place.fid()::equals);
  }

  private void startDrawing(Place p, Photo image, DataSet data, boolean area) {
    var map = MainApplication.getMap();
    if (map == null) return;
    for (var control : map.allMapModeButtons) {
      if (!(control.getAction() instanceof DrawAction draw)) continue;
      var before = Set.copyOf(data.getWays());
      data.clearSelection();
      if (!map.selectMapMode(draw)) return;
      drawing = new Drawing(p, image, data, before, area);
      refresh();
      MainApplication.getMainFrame().toFront();
      map.mapView.requestFocusInWindow();
      return;
    }
  }

  private void finishDrawing(Place p, DataSet data) {
    var pending = drawing;
    if (pending.place() != p
        || pending.data() != data
        || !Objects.equals(pending.photo(), photo.get())) {
      drawing = null;
      refresh();
      return;
    }
    var selected = data.getSelected();
    var candidate = selected.size() == 1 ? selected.iterator().next() : null;
    if (!(candidate instanceof Way way)
        || !way.isNew()
        || !way.isUsable()
        || pending.before().contains(way)
        || way.isClosed() != pending.area()
        || way.getNodes().stream().distinct().count() < (pending.area() ? 3 : 2)
        || !supports(p, TaggingPresetType.forPrimitive(way))) {
      Object[] options = {tr("Keep drawing"), tr("Cancel")};
      int choice =
          JOptionPane.showOptionDialog(
              button,
              pending.area()
                  ? tr("Close the area and select its outline.")
                  : tr("Finish and select the new line."),
              button.getText(),
              JOptionPane.DEFAULT_OPTION,
              JOptionPane.INFORMATION_MESSAGE,
              null,
              options,
              options[0]);
      if (choice == 1) drawing = null;
      refresh();
      return;
    }
    var map = MainApplication.getMap();
    for (var control : map.allMapModeButtons)
      if (control.getAction() instanceof SelectAction select) {
        map.selectMapMode(select);
        break;
      }
    drawing = null;
    refresh();
    review(p, pending.photo(), data, way, false);
  }

  private void review(Place p, Photo image, DataSet data, OsmPrimitive target, boolean newPoint) {
    var original = Map.copyOf(target.getKeys());
    var tags = new LinkedHashMap<>(p.presetTags());
    String references = target.get("ref:fotoshi");
    tags.put(
        "ref:fotoshi",
        references == null || references.isBlank()
            ? p.fid()
            : Arrays.stream(references.split(";")).map(String::strip).anyMatch(p.fid()::equals)
                ? references
                : references + ";" + p.fid());
    if (image != null && !target.hasKey("fotoshi")) tags.put("fotoshi", image.id());
    JPanel rows = new JPanel(new GridLayout(0, 1));
    Map<String, JCheckBox> choices = new LinkedHashMap<>();
    tags.forEach(
        (key, value) -> {
          String old = original.get(key);
          var box =
              new JCheckBox(
                  key
                      + "="
                      + value
                      + (old == null || old.equals(value) ? "" : " (was " + old + ")"),
                  old == null || old.equals(value) || key.equals("ref:fotoshi"));
          box.putClientProperty("html.disable", true);
          if (value.length() > 255) {
            box.setSelected(false);
            box.setEnabled(false);
          }
          rows.add(box);
          choices.put(key, box);
        });
    var scroll = new JScrollPane(rows);
    scroll.setPreferredSize(new java.awt.Dimension(440, Math.min(260, 36 + tags.size() * 24)));
    if (JOptionPane.showConfirmDialog(
                button, scroll, tr("Review tags"), JOptionPane.OK_CANCEL_OPTION)
            != JOptionPane.OK_OPTION
        || place.get() != p
        || editData() != data
        || data.isLocked()
        || !newPoint
            && (target.getDataSet() != data
                || !target.isUsable()
                || !supports(p, TaggingPresetType.forPrimitive(target)))
        || !original.equals(target.getKeys())
        || alreadyLinked(p, data)) return;
    tags.keySet()
        .removeIf(
            key ->
                !choices.get(key).isSelected() || Objects.equals(original.get(key), tags.get(key)));
    if (tags.isEmpty()) return;
    var change = new ChangePropertyCommand(data, List.of(target), tags);
    var command =
        newPoint
            ? new SequenceCommand(
                tr("Add place to OSM…"), List.of(new AddCommand(data, target), change))
            : change;
    UndoRedoHandler.getInstance().add(command);
    data.setSelected(target);
  }
}
