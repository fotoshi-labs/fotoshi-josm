// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.marktr;
import static org.openstreetmap.josm.tools.I18n.tr;

import jakarta.json.*;
import java.awt.Color;
import java.io.*;
import java.util.*;
import org.openstreetmap.josm.data.coor.LatLon;

/** The same place/FID boundary and association precedence as Fotoshi's iD provider. */
record Place(
    String fid,
    LatLon location,
    String osmId,
    String overtureId,
    String name,
    String category,
    int photoCount,
    Source source,
    List<Photo> photos,
    Map<String, String> tags,
    OvertureData overture,
    Map<String, String> definingTags,
    FotoshiSuggestions suggestions) {
  Place(
      String fid,
      LatLon location,
      String osmId,
      String overtureId,
      String name,
      String category,
      int photoCount,
      Source source,
      List<Photo> photos,
      Map<String, String> tags,
      OvertureData overture,
      Map<String, String> definingTags) {
    this(
        fid,
        location,
        osmId,
        overtureId,
        name,
        category,
        photoCount,
        source,
        photos,
        tags,
        overture,
        definingTags,
        FotoshiSuggestions.empty());
  }

  Place(
      String fid,
      LatLon location,
      String osmId,
      String overtureId,
      String name,
      String category,
      int photoCount,
      Source source,
      List<Photo> photos,
      Map<String, String> tags,
      OvertureData overture) {
    this(
        fid,
        location,
        osmId,
        overtureId,
        name,
        category,
        photoCount,
        source,
        photos,
        tags,
        overture,
        tags);
  }

  Place(
      String fid,
      LatLon location,
      String osmId,
      String overtureId,
      String name,
      String category,
      int photoCount,
      Source source,
      List<Photo> photos,
      Map<String, String> tags) {
    this(
        fid,
        location,
        osmId,
        overtureId,
        name,
        category,
        photoCount,
        source,
        photos,
        tags,
        OvertureData.empty());
  }

  String presetLabel() {
    return category
        + (definingTags.isEmpty()
            ? ""
            : "  "
                + new TreeMap<>(definingTags)
                    .entrySet().stream()
                        .filter(e -> !e.getKey().equals("name"))
                        .map(e -> e.getKey() + "=" + e.getValue())
                        .collect(java.util.stream.Collectors.joining("  ")));
  }

  static final String BASE = "https://osm.fotoshi.com/api/fotoshi/josm";

  enum Source {
    OSM(marktr("OpenStreetMap"), new Color(0xFF7900)),
    OVERTURE(marktr("Overture Maps"), new Color(0x3A7AFB)),
    FOTOSHI(marktr("Fotoshi contributors"), new Color(0xFF7900)),
    UNKNOWN(marktr("Unspecified"), new Color(0x888888));
    final String label;
    final Color color;

    Source(String label, Color color) {
      this.label = label;
      this.color = color;
    }

    String label() {
      return tr(label);
    }
  }

  String sourceLabel() {
    return source == Source.OSM ? tr("OSM {0}", osmId) : source.label();
  }

  static Source classify(String osmId, String overtureId, boolean usableTagsOrCategory) {
    if (!osmId.isBlank()) return Source.OSM;
    if (!overtureId.isBlank()) return Source.OVERTURE;
    return usableTagsOrCategory ? Source.FOTOSHI : Source.UNKNOWN;
  }

  static JsonObject read(byte[] bytes) {
    try (var reader = Json.createReader(new ByteArrayInputStream(bytes))) {
      return reader.readObject();
    }
  }

  static List<Place> tile(byte[] bytes) {
    var root = read(bytes);
    if (!"osm_overlay_v1".equals(Photo.text(root, "version", "")))
      throw new IllegalArgumentException("Unsupported overlay version");
    JsonArray places = root.getJsonArray("places");
    if (places == null || places.size() > 10000)
      throw new IllegalArgumentException("Invalid place tile");
    List<Place> result = new ArrayList<>();
    for (JsonValue value : places) {
      if (!(value instanceof JsonObject object)) continue;
      try {
        Place place = parse(object);
        if (place.photoCount > 0) result.add(place);
      } catch (IllegalArgumentException ignored) {
        /* Skip malformed records. */
      }
    }
    return List.copyOf(result);
  }

  static Place detail(byte[] bytes, String expectedFid) {
    var root = read(bytes);
    if (!"osm_overlay_v1".equals(Photo.text(root, "version", "")))
      throw new IllegalArgumentException("Unsupported overlay version");
    Place place = parse(root.getJsonObject("place"));
    if (!place.fid.equals(expectedFid))
      throw new IllegalArgumentException("Place identity mismatch");
    return place;
  }

  static Place parse(JsonObject p) {
    if (p == null) throw new IllegalArgumentException("Missing place");
    String fid = Photo.text(p, "fid", "");
    if (!fid.matches("[A-Za-z0-9_-]{1,128}")) throw new IllegalArgumentException("Invalid FID");
    JsonArray loc = p.getJsonArray("loc");
    if (loc == null
        || loc.size() != 2
        || !(loc.get(0) instanceof JsonNumber lon)
        || !(loc.get(1) instanceof JsonNumber lat))
      throw new IllegalArgumentException("Invalid place position");
    LatLon location = new LatLon(lat.doubleValue(), lon.doubleValue());
    if (!location.isValid()) throw new IllegalArgumentException("Invalid place coordinate");
    String rawOsmId =
        p.get("osm_id") instanceof JsonNumber number
            ? number.toString()
            : Photo.text(p, "osm_id", "");
    String osmId = CoverageTile.typedOsmId(rawOsmId, Photo.text(p, "osm_type", ""));
    if (!rawOsmId.isBlank() && osmId.isBlank())
      throw new IllegalArgumentException("Invalid recorded OSM association");
    String overture = Photo.text(p, "overture_id", Photo.text(p, "gers", ""));
    String category = Photo.text(p, "category", "");
    JsonObject tags = p.getJsonObject("tags");
    JsonObject primary = tags == null ? null : tags.getJsonObject("primary");
    Source source =
        classify(osmId, overture, !category.isBlank() || primary != null && !primary.isEmpty());
    List<Photo> photos = new ArrayList<>();
    JsonArray images = p.getJsonArray("images");
    if (images != null) {
      if (images.size() > 1000) throw new IllegalArgumentException("Gallery too large");
      for (JsonValue image : images)
        if (image instanceof JsonObject object) addPhoto(photos, object);
    } else if (p.get("preview") instanceof JsonObject preview) addPhoto(photos, preview);
    int count =
        p.get("image_count") instanceof JsonNumber number ? number.intValue() : photos.size();
    return new Place(
        fid,
        location,
        osmId,
        overture,
        Photo.text(p, "name", ""),
        category,
        Math.max(0, count),
        source,
        List.copyOf(photos),
        osmId.isBlank() ? presetTags(tags) : Map.of(),
        OvertureData.parse(p, overture),
        !osmId.isBlank() || primary == null
            ? Map.of()
            : primary.entrySet().stream()
                .filter(e -> e.getValue() instanceof JsonString)
                .collect(
                    java.util.stream.Collectors.toUnmodifiableMap(
                        Map.Entry::getKey, e -> ((JsonString) e.getValue()).getString())),
        FotoshiSuggestions.parse(p, photos));
  }

  private static Map<String, String> presetTags(JsonObject tags) {
    Map<String, String> result = new TreeMap<>();
    if (tags != null)
      for (String group : List.of("secondary", "primary")) {
        if (tags.get(group) instanceof JsonObject values)
          values.forEach(
              (key, value) -> {
                if (value instanceof JsonString text) result.put(key, text.getString());
              });
      }
    return Map.copyOf(result);
  }

  private static void addPhoto(List<Photo> photos, JsonObject image) {
    try {
      photos.add(Photo.fromOverlay(image));
    } catch (IllegalArgumentException ignored) {
      /* Unavailable media does not invalidate the place. */
    }
  }
}
