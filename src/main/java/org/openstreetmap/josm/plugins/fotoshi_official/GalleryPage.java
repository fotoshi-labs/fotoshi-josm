// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.JsonObject;

/** One bounded server page. The cursor is data, never an arbitrary URL. */
record GalleryPage(Place place, String nextCursor) {
  static GalleryPage parse(byte[] bytes, String expectedFid) {
    Place place = Place.detail(bytes, expectedFid);
    JsonObject pagination = Place.read(bytes).getJsonObject("pagination");
    if (pagination == null || !pagination.containsKey("next_cursor")) {
      throw new IllegalArgumentException("Missing gallery pagination");
    }
    String next = Photo.text(pagination, "next_cursor", "");
    if (!next.isEmpty() && !next.matches("[A-Za-z0-9_-]{1,512}")) {
      throw new IllegalArgumentException("Invalid gallery cursor");
    }
    if (place.photos().size() > 30) throw new IllegalArgumentException("Gallery page too large");
    return new GalleryPage(place, next);
  }
}
