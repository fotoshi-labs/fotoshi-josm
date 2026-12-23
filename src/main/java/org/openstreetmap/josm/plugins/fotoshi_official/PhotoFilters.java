// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.marktr;
import static org.openstreetmap.josm.tools.I18n.tr;

import jakarta.json.*;
import java.io.*;
import java.util.*;

/** Stable service identifiers are distinct from translated UI labels. */
final class PhotoFilters {
  record Option(String id, String label, String field) {}

  // Extraction anchors for the English fallback labels in the service manifest.
  private static final String[] LABELS = {
    marktr("Indoor"),
    marktr("Outdoor"),
    marktr("Entrance"),
    marktr("Food"),
    marktr("Accessibility"),
    marktr("Menu"),
    marktr("Information"),
    marktr("Construction"),
    marktr("Unclassified")
  };

  static java.util.List<Option> bundled() {
    try (InputStream in =
        PhotoFilters.class.getResourceAsStream("/data/photo-filter-manifest.json")) {
      if (in == null) throw new IllegalStateException("Missing photo filter manifest");
      return parse(Json.createReader(in).readObject());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  static java.util.List<Option> parse(JsonObject manifest) {
    if (manifest.getInt("version", -1) != 1)
      throw new IllegalArgumentException("Unsupported photo filter manifest");
    JsonArray array = manifest.getJsonArray("options");
    if (array == null || array.isEmpty() || array.size() > 32)
      throw new IllegalArgumentException("Invalid photo filters");
    var result = new ArrayList<Option>();
    var ids = new HashSet<String>();
    for (JsonValue entry : array) {
      if (!(entry instanceof JsonObject o))
        throw new IllegalArgumentException("Invalid photo filter");
      String id = Photo.text(o, "id", ""),
          label = Photo.text(o, "label", ""),
          field = Photo.text(o, "field", "");
      if (!id.matches("[a-z][a-z0-9_]{0,47}")
          || label.isBlank()
          || label.length() > 64
          || !ids.add(id)
          || !Set.of("scene_type", "photo_types", "unclassified").contains(field))
        throw new IllegalArgumentException("Invalid photo filter");
      result.add(new Option(id, label, field));
    }
    if (result.stream().filter(o -> o.field().equals("unclassified")).count() != 1)
      throw new IllegalArgumentException("Missing unclassified filter");
    return java.util.List.copyOf(result);
  }

  static Set<String> all(java.util.List<Option> options) {
    return options.stream()
        .map(Option::id)
        .collect(java.util.stream.Collectors.toUnmodifiableSet());
  }

  static String label(Option option) {
    return tr(option.label());
  }

  static boolean matches(Photo photo, java.util.List<Option> options, Set<String> selected) {
    if (selected.containsAll(all(options))) return true;
    boolean classified = false;
    for (Option option : options) {
      boolean match =
          switch (option.field()) {
            case "scene_type" -> photo.sceneType().equals(option.id());
            case "photo_types" -> photo.photoTypes().contains(option.id());
            default -> false;
          };
      classified |= match;
      if (match && selected.contains(option.id())) return true;
    }
    return !classified
        && options.stream()
            .anyMatch(o -> o.field().equals("unclassified") && selected.contains(o.id()));
  }
}
