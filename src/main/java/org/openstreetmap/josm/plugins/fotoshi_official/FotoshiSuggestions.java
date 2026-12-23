// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.*;
import java.net.URI;
import java.util.*;

/** Bounded public suggestion projection, separate from source tags and display names. */
record FotoshiSuggestions(List<Item> items, String status, String nameSource) {
  record Evidence(String photoId, String text) {}

  record Item(String key, String value, String version, List<Evidence> evidence) {
    boolean reference() {
      return key.equals("address") || key.startsWith("addr:");
    }

    boolean hours() {
      return key.equals("opening_hours");
    }
  }

  static FotoshiSuggestions empty() {
    return new FotoshiSuggestions(List.of(), "not_requested", "");
  }

  static boolean safe(String value, int limit) {
    return !value.isBlank()
        && value.length() <= limit
        && value.chars().noneMatch(Character::isISOControl);
  }

  static FotoshiSuggestions parse(JsonObject place, List<Photo> photos) {
    List<Item> out = new ArrayList<>();
    Set<String> visible = new HashSet<>();
    photos.forEach(photo -> visible.add(photo.id()));
    Map<String, String> seen = new HashMap<>();
    Set<String> conflicts = new HashSet<>();
    if (place.get("tags_suggested") instanceof JsonArray rows) {
      for (JsonValue row : rows.subList(0, Math.min(32, rows.size()))) {
        if (!(row instanceof JsonObject item)) continue;
        String key = Photo.text(item, "key", ""),
            value = Photo.text(item, "value", ""),
            version = Photo.text(item, "mapping_version", "");
        if (!valid(key, value, version) || !safe(Photo.text(item, "run_id", ""), 160)) continue;
        List<Evidence> evidence = new ArrayList<>();
        if (item.get("evidence") instanceof JsonArray entries)
          for (JsonValue raw : entries.subList(0, Math.min(100, entries.size()))) {
            if (!(raw instanceof JsonObject e)) continue;
            String photo = Photo.text(e, "photo_id", ""), text = Photo.text(e, "text", "");
            if (visible.contains(photo) && safe(text, 240)) evidence.add(new Evidence(photo, text));
          }
        if (!evidence.isEmpty()) {
          String previous = seen.putIfAbsent(key, value);
          if (previous == null) out.add(new Item(key, value, version, List.copyOf(evidence)));
          else if (!previous.equals(value)) conflicts.add(key);
        }
      }
    }
    out.removeIf(item -> conflicts.contains(item.key()));
    return new FotoshiSuggestions(
        List.copyOf(out),
        Photo.text(place, "suggested_tags_status", "not_requested"),
        Photo.text(place, "name_source", ""));
  }

  static Item forTarget(Item item, org.openstreetmap.josm.data.osm.OsmPrimitive target) {
    if (target == null) return item;
    String key = item.key();
    if (Set.of("phone", "website", "email").contains(key)
        && !target.hasKey(key)
        && target.hasKey("contact:" + key)) key = "contact:" + key;
    String current = target.get(key);
    if (current != null && equivalent(key, current, item.value()))
      return new Item(key, current, item.version(), item.evidence());
    return new Item(key, item.value(), item.version(), item.evidence());
  }

  private static boolean equivalent(String key, String current, String proposed) {
    for (String part : current.split(";")) {
      String value = part.trim();
      if (key.endsWith("phone")
          && value.startsWith("+")
          && value.replaceAll("[^+0-9]", "").equals(proposed)) return true;
      if (key.endsWith("email")) {
        int at = value.lastIndexOf('@');
        if (at > 0
            && (value.substring(0, at) + value.substring(at).toLowerCase(Locale.ROOT))
                .equals(proposed)) return true;
      }
      if (key.endsWith("website"))
        try {
          URI a = URI.create(value.matches("(?i)^https?://.*") ? value : "https://" + value),
              b = URI.create(proposed);
          if (Objects.equals(a.getHost(), b.getHost())
              && Objects.equals(a.getPath(), b.getPath())
              && Objects.equals(a.getQuery(), b.getQuery())) return true;
        } catch (IllegalArgumentException ignored) {
        }
    }
    return current.equals(proposed);
  }

  static boolean valid(String key, String value, String version) {
    if (!safe(value, 255)) return false;
    boolean v1 = version.equals("fpi_osm_attributes_v1"),
        v2 = version.equals("fpi_osm_attributes_v2"),
        v3 = version.equals("fpi_osm_attributes_v3");
    if (!v1 && !v2 && !v3) return false;
    if (Set.of("outdoor_seating", "shelter", "bench", "handrail").contains(key))
      return value.equals("yes");
    if (key.equals("building:material"))
      return Set.of("stone", "brick", "wood", "concrete").contains(value);
    if (v1) return false;
    // Reserved reviewed-name extension: never infer a candidate from features.name.
    if (key.equals("name")) return v3;
    // Address components/raw address text are always reference-only, never direct writes.
    if (key.equals("address") || key.matches("addr:[a-z_]+")) return true;
    if (key.equals("opening_hours")) return true;
    if (key.equals("phone") || key.equals("contact:phone"))
      return value.matches("\\+[1-9][0-9]{6,14}");
    if (key.equals("email") || key.equals("contact:email"))
      return value.matches("[^\\s@]+@[^\\s@]+\\.[A-Za-z]{2,63}");
    if (key.equals("website") || key.equals("contact:website")) {
      try {
        URI uri = URI.create(value);
        String host = uri.getHost();
        return Set.of("http", "https").contains(uri.getScheme())
            && host != null
            && host.contains(".")
            && uri.getUserInfo() == null
            && uri.getPort() == -1
            && !host.matches("(?i).*(?:\\.local|\\.internal|\\.invalid|\\.test)$");
      } catch (IllegalArgumentException error) {
        return false;
      }
    }
    if (Set.of("self_service", "takeaway", "delivery").contains(key))
      return Set.of("yes", "no").contains(value);
    if (key.equals("internet_access")) return Set.of("wlan", "no").contains(value);
    return key.matches(
            "payment:(cash|coins|notes|cards|credit_cards|debit_cards|visa|mastercard|american_express|contactless|apple_pay|google_pay)")
        && Set.of("yes", "no").contains(value);
  }
}
