// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.io.IOException;

/** Probe opt-in projections once; older JOSM routes retain attributes and normal browsing. */
final class GalleryLoader {
  @FunctionalInterface
  interface Fetcher {
    byte[] get(String url) throws IOException;
  }

  private final Fetcher fetcher;
  private boolean evidenceSupported;
  private boolean suggestionsSupported = true, attributesSupported = true;

  GalleryLoader() {
    this(url -> Network.get(url, null, 2_000_000));
    evidenceSupported = Boolean.getBoolean("fotoshi.gallery.photoEvidence");
  }

  GalleryLoader(Fetcher fetcher) {
    this.fetcher = fetcher;
    evidenceSupported = true;
  }

  record Complete(
      Place place, java.util.List<Photo> photos, java.util.List<PhotoFilters.Option> filters) {}

  Complete complete(Place place) throws IOException {
    var photos = new java.util.LinkedHashMap<String, Photo>();
    var cursors = new java.util.HashSet<String>();
    String cursor = "";
    java.util.List<PhotoFilters.Option> filters = null;
    Place detail = place;
    for (int i = 0; i < 100; i++) {
      if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
      if (!cursors.add(cursor)) throw new IOException("Repeated gallery cursor");
      GalleryPage page = load(place, cursor);
      detail = page.place();
      if (page.filters() == null) throw new IOException("Photo filters unavailable");
      if (filters == null) filters = page.filters();
      else if (!filters.equals(page.filters()))
        throw new IOException("Photo filter manifest changed");
      for (Photo photo : detail.photos())
        if (photos.putIfAbsent(photo.id(), photo) != null)
          throw new IOException("Duplicate gallery photo");
      if (page.nextCursor().isEmpty()) {
        if (photos.size() != detail.photoCount()) throw new IOException("Incomplete gallery");
        return new Complete(detail, java.util.List.copyOf(photos.values()), filters);
      }
      cursor = page.nextCursor();
    }
    throw new IOException("Gallery exceeds filter page limit");
  }

  GalleryPage load(Place place, String cursor) throws IOException {
    String path = Place.BASE + "/places/" + place.fid();
    String query = cursor.isEmpty() ? "" : "cursor=" + cursor;
    String prefix = path + "?" + (query.isEmpty() ? "" : query + "&");
    if (evidenceSupported)
      try {
        return GalleryPage.parse(
            fetcher.get(prefix + "include=overture_tags,suggested_tags,photo_evidence"),
            place.fid());
      } catch (Network.HttpFailure error) {
        if (error.status != 400) throw error;
        evidenceSupported = false;
      }
    if (suggestionsSupported)
      try {
        return GalleryPage.parse(
            fetcher.get(prefix + "include=overture_tags,suggested_tags"), place.fid());
      } catch (Network.HttpFailure error) {
        if (error.status != 400) throw error;
        suggestionsSupported = false;
      }
    if (attributesSupported && !place.overtureId().isBlank())
      try {
        return GalleryPage.parse(fetcher.get(prefix + "include=overture_tags"), place.fid());
      } catch (Network.HttpFailure error) {
        if (error.status != 400) throw error;
        attributesSupported = false;
      }
    return GalleryPage.parse(fetcher.get(path + (query.isEmpty() ? "" : "?" + query)), place.fid());
  }
}
