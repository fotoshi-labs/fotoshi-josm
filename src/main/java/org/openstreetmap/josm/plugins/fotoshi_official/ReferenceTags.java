// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.util.*;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.gui.tagging.presets.*;
import org.openstreetmap.josm.gui.tagging.presets.items.*;

/** OSM attributes come from the editor dataset; provider suggestions remain independent. */
final class ReferenceTags {
  private ReferenceTags() {}

  static OsmPrimitive object(Place place, DataSet data) {
    if (place == null || data == null) return null;
    OsmPrimitive object =
        place.osmId().isBlank()
            ? MappingEdits.mappedSuggestions(data).get(place.fid())
            : data.getPrimitiveById(SimplePrimitiveId.fromString(place.osmId()));
    return object != null && object.isUsable() ? object : null;
  }

  static Map<String, String> tags(Place place, OsmPrimitive object) {
    if (object != null && object.isUsable()) return Map.copyOf(object.getKeys());
    return place.osmId().isBlank() ? place.tags() : Map.of();
  }

  static Map<String, String> defining(TaggingPreset preset, Map<String, String> tags) {
    Map<String, String> defining = new TreeMap<>();
    for (var item : preset.data)
      if (item instanceof KeyedItem keyed
          && (item instanceof Key || keyed.isKeyRequired())
          && tags.containsKey(keyed.key)) defining.put(keyed.key, tags.get(keyed.key));
    return defining;
  }

  static Place display(Place place, OsmPrimitive object) {
    if (place == null || object == null && place.osmId().isBlank()) return place;
    Map<String, String> tags = tags(place, object);
    TaggingPreset preset =
        object == null
            ? null
            : TaggingPresets.getMatchingPresets(object).stream()
                .max(Comparator.comparingInt(p -> defining(p, tags).size()))
                .orElse(null);
    String category = preset == null ? tr("Photographed place") : preset.getLocaleName();
    String name = object == null ? "" : object.getName();
    if (name == null) name = "";
    return new Place(
        place.fid(),
        place.location(),
        place.osmId(),
        place.overtureId(),
        name,
        category,
        place.photoCount(),
        place.source(),
        place.photos(),
        tags,
        place.overture(),
        preset == null ? Map.of() : defining(preset, tags),
        place.suggestions());
  }
}
