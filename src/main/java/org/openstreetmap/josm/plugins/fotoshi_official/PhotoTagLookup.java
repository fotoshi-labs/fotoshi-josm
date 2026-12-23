// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.*;
import java.io.*;
import java.util.*;
import org.openstreetmap.josm.data.coor.LatLon;

/** Resolve explicit photo references only. The editor gallery remains the source of photo data. */
final class PhotoTagLookup {
  private static final String BASE = "https://api.fotoshi.com/v1/places?oid=";
  private static final int CACHE_SIZE = 256;
  private final GalleryLoader.Fetcher fetcher;
  private final Map<String, Optional<Place>> cache = new LinkedHashMap<>(32, 0.75f, true);

  PhotoTagLookup() {
    this(url -> Network.get(url, null, 2_000_000));
  }

  PhotoTagLookup(GalleryLoader.Fetcher fetcher) {
    this.fetcher = fetcher;
  }

  static List<String> ids(Map<String, String> tags) {
    Set<String> ids = new LinkedHashSet<>();
    for (String key : List.of("fotoshi", "fotoshi:photo", "image:fotoshi")) {
      String value = tags.get(key);
      if (value != null)
        for (String part : value.split(";")) {
          String id = part.strip();
          if (id.matches("[A-Za-z0-9_-]{1,100}")) ids.add(id);
        }
    }
    return List.copyOf(ids);
  }

  // The viewer's single background worker serializes network lookups. Cache reads/writes can also
  // occur on the EDT when a regular gallery finishes loading.
  Optional<Place> resolve(String id) throws IOException {
    if (!id.matches("[A-Za-z0-9_-]{1,100}")) return Optional.empty();
    synchronized (cache) {
      if (cache.containsKey(id)) return cache.get(id);
    }
    Optional<Place> resolved;
    try {
      resolved = parse(fetcher.get(BASE + id + "&limit=1"), id);
    } catch (Network.HttpFailure error) {
      if (error.status != 404) throw error;
      resolved = Optional.empty();
    }
    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    put(id, resolved);
    return resolved;
  }

  void forget(String id) {
    synchronized (cache) {
      cache.remove(id);
    }
  }

  void remember(Place place) {
    Place stub =
        new Place(
            place.fid(),
            place.location(),
            place.osmId(),
            place.overtureId(),
            place.name(),
            place.category(),
            place.photoCount(),
            place.source(),
            List.of(),
            Map.of());
    for (Photo photo : place.photos()) put(photo.id(), Optional.of(stub));
  }

  private void put(String id, Optional<Place> place) {
    synchronized (cache) {
      cache.put(id, place);
      while (cache.size() > CACHE_SIZE) cache.remove(cache.keySet().iterator().next());
    }
  }

  static Optional<Place> parse(byte[] bytes, String id) throws IOException {
    try (var reader = Json.createReader(new ByteArrayInputStream(bytes))) {
      JsonArray rows = reader.readArray();
      if (rows.isEmpty()) return Optional.empty();
      if (rows.size() != 1) throw new IOException("Unexpected photo lookup response");
      JsonObject row = rows.getJsonObject(0);
      String fid = Photo.text(row, "fid", "");
      JsonArray photos = row.getJsonArray("images");
      if (!fid.matches("[A-Za-z0-9_-]{1,128}")
          || photos == null
          || photos.stream()
              .noneMatch(
                  value ->
                      value instanceof JsonObject photo
                          && id.equals(Photo.text(photo, "oid", ""))
                          && fid.equals(Photo.text(photo, "fid", fid))))
        throw new IOException("Photo lookup identity mismatch");
      JsonObject geometry = row.getJsonObject("geom");
      if (geometry == null) throw new IOException("Missing place location");
      LatLon location =
          new LatLon(
              geometry.getJsonNumber("y").doubleValue(), geometry.getJsonNumber("x").doubleValue());
      if (!location.isValid()) throw new IOException("Invalid place location");
      String rawId =
          row.get("osm_id") instanceof JsonNumber number
              ? number.toString()
              : Photo.text(row, "osm_id", "");
      String osmId = CoverageTile.typedOsmId(rawId, Photo.text(row, "osm_type", ""));
      String overture = Photo.text(row, "overture_id", "");
      String category = Photo.text(row, "category", "");
      return Optional.of(
          new Place(
              fid,
              location,
              osmId,
              overture,
              "",
              category,
              1,
              Place.classify(osmId, overture, !category.isBlank()),
              List.of(),
              Map.of()));
    } catch (RuntimeException error) {
      throw new IOException("Invalid photo lookup response", error);
    }
  }
}
