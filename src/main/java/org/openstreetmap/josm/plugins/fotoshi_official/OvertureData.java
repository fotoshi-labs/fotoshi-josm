// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.*;
import java.util.*;

/**
 * Same version/identity gate and suggestion allowlist as Fotoshi iD. Addresses are reference only.
 */
record OvertureData(Map<String, String> tags, List<String> addresses, boolean available) {
  private static final Set<String> KEYS =
      Set.of(
          "website",
          "phone",
          "email",
          "contact:facebook",
          "contact:instagram",
          "contact:twitter",
          "contact:linkedin",
          "contact:youtube",
          "contact:tiktok",
          "brand",
          "brand:wikidata");

  static OvertureData empty() {
    return new OvertureData(Map.of(), List.of(), false);
  }

  static OvertureData parse(JsonObject place, String id) {
    if (!(place.get("overture") instanceof JsonObject data)
        || !id.equals(Photo.text(data, "overture_id", ""))
        || !(data.get("mapping_version") instanceof JsonNumber version)
        || !version.toString().equals("1")) return empty();
    Map<String, String> tags = new TreeMap<>();
    if (data.get("tags") instanceof JsonObject values)
      values.forEach(
          (key, value) -> {
            if (KEYS.contains(key)
                && value instanceof JsonString text
                && safe(text.getString())
                && (!key.equals("brand:wikidata") || text.getString().matches("Q[1-9][0-9]*"))
                && (!key.equals("brand") || !text.getString().contains(";")))
              tags.put(key, text.getString());
          });
    List<String> addresses = new ArrayList<>();
    if (data.get("address_text") instanceof JsonArray values)
      for (JsonValue value : values)
        if (value instanceof JsonString text && safe(text.getString()))
          addresses.add(text.getString());
    return new OvertureData(Map.copyOf(tags), List.copyOf(addresses), true);
  }

  private static boolean safe(String value) {
    return !value.isBlank()
        && value.length() <= 255
        && value.chars().noneMatch(c -> c < 32 || c == 127);
  }

  Map<String, String> suggestions(String id) {
    Map<String, String> result = new TreeMap<>(tags);
    if (id.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
      result.put("ref:gers", id);
    return result;
  }
}
