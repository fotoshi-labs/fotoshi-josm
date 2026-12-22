// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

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

  private record Drawing(
      Place place,
      Photo photo,
      DataSet data,
      Set<Way> before,
      boolean area,
      Map<String, String> tags) {}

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

  static boolean supports(Map<String, String> tags, TaggingPresetType type) {
    if ("plant".equals(tags.get("natural"))) return type == TaggingPresetType.NODE;
    var presets = TaggingPresets.getMatchingPresets(null, tags, false);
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
    var proposed = new LinkedHashMap<>(p.presetTags());
    proposed.put("ref:fotoshi", p.fid());
    if (image != null) proposed.put("fotoshi", image.id());
    var table = new TagReviewTable(proposed);
    Map<String, String> tags;
    while (true) {
      if (JOptionPane.showConfirmDialog(
              button, table.panel(), tr("Review tags"), JOptionPane.OK_CANCEL_OPTION)
          != JOptionPane.OK_OPTION) return;
      try {
        tags = table.values();
        break;
      } catch (IllegalArgumentException error) {
        JOptionPane.showMessageDialog(button, error.getMessage());
      }
    }
    if (p != place.get() || data != editData() || data.isLocked() || alreadyLinked(p, data)) return;
    chooseGeometry(p, image, data, tags);
  }

  private void chooseGeometry(Place p, Photo image, DataSet data, Map<String, String> tags) {
    var selected = data.getSelected();
    var target = selected.size() == 1 ? selected.iterator().next() : null;
    var options = new LinkedHashMap<String, Runnable>();
    if (supports(tags, TaggingPresetType.NODE))
      options.put(tr("Create point"), () -> apply(p, data, new Node(p.location()), true, tags));
    if (supports(tags, TaggingPresetType.WAY))
      options.put(tr("Draw line"), () -> startDrawing(p, image, data, false, tags));
    if (supports(tags, TaggingPresetType.CLOSEDWAY))
      options.put(tr("Draw area"), () -> startDrawing(p, image, data, true, tags));
    if (target != null
        && target.isUsable()
        && supports(tags, TaggingPresetType.forPrimitive(target)))
      options.put(tr("Use selected object"), () -> reviewExisting(p, data, target, tags));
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

  private void startDrawing(
      Place p, Photo image, DataSet data, boolean area, Map<String, String> tags) {
    var map = MainApplication.getMap();
    if (map == null) return;
    for (var control : map.allMapModeButtons) {
      if (!(control.getAction() instanceof DrawAction draw)) continue;
      var before = Set.copyOf(data.getWays());
      data.clearSelection();
      if (!map.selectMapMode(draw)) return;
      drawing = new Drawing(p, image, data, before, area, tags);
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
        || !supports(pending.tags(), TaggingPresetType.forPrimitive(way))) {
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
    reviewExisting(p, data, way, pending.tags());
  }

  private void reviewExisting(
      Place p, DataSet data, OsmPrimitive target, Map<String, String> reviewed) {
    var original = Map.copyOf(target.getKeys());
    var tags = new LinkedHashMap<>(reviewed);
    String references = target.get("ref:fotoshi");
    if (tags.containsKey("ref:fotoshi") && references != null && !references.isBlank()) {
      String reference = tags.get("ref:fotoshi");
      tags.put(
          "ref:fotoshi",
          Arrays.stream(references.split(";")).map(String::strip).anyMatch(reference::equals)
              ? references
              : references + ";" + reference);
    }
    if (target.hasKey("fotoshi") && !Objects.equals(target.get("fotoshi"), tags.get("fotoshi"))) {
      if (tags.containsKey("fotoshi")) {
        var copy = new JTextField(tags.get("fotoshi"));
        copy.setEditable(false);
        JOptionPane.showMessageDialog(
            button,
            new Object[] {
              tr(
                  "This object already has a Fotoshi photo tag. Edit it manually in the Tags"
                      + " panel."),
              copy
            });
        return;
      }
    }
    var conflicts = new ArrayList<String>();
    tags.forEach(
        (key, value) -> {
          if (original.containsKey(key) && !original.get(key).equals(value))
            conflicts.add(key + "=" + original.get(key) + " → " + value);
        });
    if (!conflicts.isEmpty()
        && JOptionPane.showConfirmDialog(
                button, conflicts.toArray(), tr("Replace OSM tag"), JOptionPane.OK_CANCEL_OPTION)
            != JOptionPane.OK_OPTION) return;
    if (!original.equals(target.getKeys())) return;
    apply(p, data, target, false, tags);
  }

  private void apply(
      Place p, DataSet data, OsmPrimitive target, boolean newPoint, Map<String, String> reviewed) {
    if (place.get() != p
        || editData() != data
        || data.isLocked()
        || alreadyLinked(p, data)
        || !supports(reviewed, TaggingPresetType.forPrimitive(target))
        || !newPoint && (target.getDataSet() != data || !target.isUsable())) return;
    var tags = new LinkedHashMap<>(reviewed);
    tags.entrySet().removeIf(entry -> Objects.equals(target.get(entry.getKey()), entry.getValue()));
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
