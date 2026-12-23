// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import jakarta.json.*;
import java.net.URI;
import org.openstreetmap.josm.data.coor.LatLon;

record Photo(
    String id,
    String creator,
    String captured,
    String precision,
    String license,
    String imageUrl,
    String thumbnailUrl,
    String websiteUrl,
    LatLon location,
    Double heading,
    String username,
    String sceneType,
    java.util.Set<String> photoTypes,
    java.util.Map<String, String> evidence) {
  Photo(
      String id,
      String creator,
      String captured,
      String precision,
      String license,
      String imageUrl,
      String thumbnailUrl,
      String websiteUrl,
      LatLon location,
      Double heading,
      String username,
      String sceneType,
      java.util.Set<String> photoTypes) {
    this(
        id,
        creator,
        captured,
        precision,
        license,
        imageUrl,
        thumbnailUrl,
        websiteUrl,
        location,
        heading,
        username,
        sceneType,
        photoTypes,
        java.util.Map.of());
  }

  Photo(
      String id,
      String creator,
      String captured,
      String precision,
      String license,
      String imageUrl,
      String thumbnailUrl,
      String websiteUrl,
      LatLon location,
      Double heading,
      String username) {
    this(
        id,
        creator,
        captured,
        precision,
        license,
        imageUrl,
        thumbnailUrl,
        websiteUrl,
        location,
        heading,
        username,
        "unknown",
        java.util.Set.of());
  }

  Photo(
      String id,
      String creator,
      String captured,
      String precision,
      String license,
      String imageUrl,
      String thumbnailUrl,
      String websiteUrl,
      LatLon location,
      Double heading) {
    this(
        id,
        creator,
        captured,
        precision,
        license,
        imageUrl,
        thumbnailUrl,
        websiteUrl,
        location,
        heading,
        "");
  }

  Photo(
      String id,
      String creator,
      String captured,
      String precision,
      String license,
      String imageUrl,
      String thumbnailUrl,
      String websiteUrl,
      LatLon location) {
    this(
        id,
        creator,
        captured,
        precision,
        license,
        imageUrl,
        thumbnailUrl,
        websiteUrl,
        location,
        null);
  }

  static Double photoHeading(JsonObject image) {
    if (!(image.get("compass_angle") instanceof JsonNumber value)) return null;
    double angle = value.doubleValue();
    if (!Double.isFinite(angle) || Math.abs(angle) > 360) return null;
    return (angle % 360 + 360) % 360;
  }

  String surveyDate() {
    // Older gallery responses expose a complete capture date without source precision.
    if (!java.util.Set.of("day", "second", "minute", "hour", "unspecified").contains(precision)
        || !captured.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return "";
    try {
      var date = java.time.LocalDate.parse(captured);
      return date.getYear() > 0 && !date.isAfter(java.time.LocalDate.now()) ? date.toString() : "";
    } catch (java.time.DateTimeException invalid) {
      return "";
    }
  }

  String captureLabel() {
    if (captured.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
      if ("month".equals(precision)) return captured.substring(0, 7);
      if ("year".equals(precision)) return captured.substring(0, 4);
    }
    return captured;
  }

  String profileUrl() {
    String handle = username.trim().replaceFirst("^@", "");
    if (handle.equalsIgnoreCase("anon") || !handle.matches("[\\p{L}\\p{N}_.-]{1,128}")) return "";
    try {
      return new java.net.URI("https", "fotoshi.com", "/user/" + handle, null).toASCIIString();
    } catch (java.net.URISyntaxException e) {
      return "";
    }
  }

  String compactMetadata() {
    String author = username.isBlank() ? creator : "@" + username.replaceFirst("^@", "");
    String licence =
        switch (license) {
          case "CC-BY-4.0", "CC-BY-3.0", "CC-BY-2.0", "CC BY" -> "CC-BY";
          case "CC-BY-SA-4.0", "CC-BY-SA-3.0", "CC-BY-SA-2.0", "CC BY-SA" -> "CC-BY-SA";
          case "CC0-1.0" -> "CC0";
          default -> license;
        };
    return author + " | " + captureLabel() + " | " + licence;
  }

  String attribution() {
    String label =
        switch (license) {
          case "CC-BY-4.0", "CC-BY-3.0", "CC-BY-2.0" -> "CC BY";
          case "CC-BY-SA-4.0", "CC-BY-SA-3.0", "CC-BY-SA-2.0" -> "CC BY-SA";
          case "CC0-1.0" -> "CC0";
          default -> license;
        };
    return tr("Photo by {0} - {1}", creator, label);
  }

  static String text(JsonObject object, String key, String fallback) {
    return object.get(key) instanceof JsonString value && !value.getString().isBlank()
        ? value.getString()
        : fallback;
  }

  static String publicUrl(String value) {
    URI uri = URI.create(value);
    // Trust only public Fotoshi rendition URLs, never originals, local hosts or arbitrary remote
    // input.
    if (!"https".equals(uri.getScheme())
        || !"cdn.fotoshi.com".equals(uri.getHost())
        || uri.getUserInfo() != null
        || uri.getPort() != -1
        || !(uri.getPath().matches("/images/[A-Za-z0-9_-]+-(640|1280|2048|2560)\\.(jpeg|jpg|webp)")
            || uri.getPath().matches("/thumbnails/[A-Za-z0-9_-]+\\.(jpeg|jpg|webp)")))
      throw new IllegalArgumentException("Unsupported public image URL");
    return value;
  }

  static LatLon photoLocation(JsonObject image) {
    if ("place".equals(text(image, "location_source", ""))) return null;
    if (!(image.get("loc") instanceof JsonArray loc)
        || loc.size() != 2
        || !(loc.get(0) instanceof JsonNumber lon)
        || !(loc.get(1) instanceof JsonNumber lat)) return null;
    LatLon location = new LatLon(lat.doubleValue(), lon.doubleValue());
    return location.isValid() ? location : null;
  }

  private static java.util.Set<String> types(JsonObject image) {
    if (!(image.get("photo_types") instanceof JsonArray array)) return java.util.Set.of();
    if (array.size() > 32) throw new IllegalArgumentException("Too many photo types");
    return array.stream()
        .filter(v -> v instanceof JsonString)
        .map(v -> ((JsonString) v).getString())
        .filter(v -> v.matches("[a-z][a-z0-9_]{0,47}"))
        .collect(java.util.stream.Collectors.toUnmodifiableSet());
  }

  static Photo fromOverlay(JsonObject image) {
    String id = text(image, "oid", "");
    if (!id.matches("[A-Za-z0-9_-]{1,100}"))
      throw new IllegalArgumentException("Invalid photo identity");
    String captured = text(image, "captured_at", tr("Capture date unknown"));
    // This integration currently exposes capture timestamps; show only their calendar date.
    if (captured.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T.*")) {
      try {
        captured =
            java.time.LocalDate.from(
                    java.time.format.DateTimeFormatter.ISO_DATE_TIME.parse(captured))
                .toString();
      } catch (java.time.DateTimeException invalid) {
        captured = tr("Capture date unknown");
      }
    }
    String website = text(image, "fotoshi_url", "");
    if (!website.isBlank()) {
      URI uri = URI.create(website);
      if (!"https".equals(uri.getScheme())
          || !("fotoshi.com".equals(uri.getHost()) || "www.fotoshi.com".equals(uri.getHost()))
          || !uri.getPath().equals("/photo/" + id)
          || uri.getUserInfo() != null
          || uri.getPort() != -1) throw new IllegalArgumentException("Invalid canonical photo URL");
    }
    return new Photo(
        id,
        text(image, "creator_name", text(image, "username", tr("Creator unknown"))),
        captured,
        text(image, "source_capture_precision", "unspecified"),
        text(image, "license", tr("Licence unspecified")),
        publicUrl(text(image, "display_url", "")),
        text(image, "thumbnail_url", "").isBlank()
            ? ""
            : publicUrl(text(image, "thumbnail_url", "")),
        website,
        photoLocation(image),
        photoHeading(image),
        text(image, "username", ""),
        text(image, "scene_type", "unknown"),
        types(image),
        PhotoEvidence.parse(image.get("photo_evidence")));
  }
}
