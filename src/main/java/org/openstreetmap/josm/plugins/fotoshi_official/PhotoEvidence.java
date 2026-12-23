// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;
import java.util.*;
import org.openstreetmap.josm.data.osm.OsmPrimitive;

/** Gallery observations are advisory. This projection does not authorize tag writes. */
final class PhotoEvidence {
  private static final Set<String> VISIBLE =
      Set.of(
          "building:colour",
          "colour",
          "tactile_paving",
          "highway",
          "bench",
          "shelter",
          "name",
          "opening_hours",
          "contact_details",
          "internet_access",
          "payment_methods",
          "self_service",
          "takeaway",
          "delivery");
  private static final Set<String> PAVED =
      Set.of(
          "paved",
          "asphalt",
          "concrete",
          "concrete:lanes",
          "concrete:plates",
          "paving_stones",
          "sett",
          "unhewn_cobblestone",
          "cobblestone",
          "metal",
          "wood");
  private static final Set<String> UNPAVED =
      Set.of(
          "unpaved",
          "compacted",
          "fine_gravel",
          "gravel",
          "pebblestone",
          "dirt",
          "earth",
          "ground",
          "mud",
          "sand",
          "grass",
          "woodchips");

  record Observation(String key, String value) {
    boolean agrees(String current) {
      if (current == null) return false;
      if (key.equals("highway") && value.equals("visible")) return current.equals("steps");
      if (value.equals("visible"))
        return Set.of("shelter", "bench", "tactile_paving").contains(key) && current.equals("yes");
      if (key.equals("surface")) return (value.equals("paved") ? PAVED : UNPAVED).contains(current);
      return current.equals(value);
    }

    String label() {
      return switch (key) {
        case "highway" -> tr("Possible missing steps. Check which section of the way is affected.");
        case "opening_hours" -> tr("Opening hours may be visible.");
        case "shelter" -> tr("Possible shelter at the stop.");
        default -> tr("Photo evidence: {0}={1}", key, value);
      };
    }
  }

  private PhotoEvidence() {}

  static Map<String, String> parse(JsonValue raw) {
    if (!(raw instanceof JsonObject object)) return Map.of();
    Map<String, String> result = new TreeMap<>();
    object.forEach(
        (key, entry) -> {
          if (!(entry instanceof JsonString string)) return;
          String value = string.getString();
          boolean valid =
              switch (key) {
                case "surface" -> Set.of("paved", "unpaved").contains(value);
                case "handrail", "outdoor_seating" -> value.equals("yes");
                case "building:material" ->
                    Set.of("brick", "concrete", "stone", "wood").contains(value);
                default -> VISIBLE.contains(key) && value.equals("visible");
              };
          if (valid) result.put(key, value);
        });
    return Collections.unmodifiableMap(result);
  }

  static boolean available(Place place) {
    return place.photos().stream().anyMatch(photo -> !photo.evidence().isEmpty());
  }

  static Map<Observation, List<String>> observations(Place place) {
    Map<Observation, List<String>> result = new LinkedHashMap<>();
    for (var photo : place.photos())
      photo
          .evidence()
          .forEach(
              (key, value) ->
                  result
                      .computeIfAbsent(new Observation(key, value), ignored -> new ArrayList<>())
                      .add(photo.id()));
    return result;
  }

  static boolean matches(Place place, OsmPrimitive target) {
    return target != null
        && !place.osmId().isBlank()
        && org.openstreetmap.josm.data.osm.SimplePrimitiveId.fromString(place.osmId())
            .equals(target.getPrimitiveId());
  }
}
