// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.*;
import java.util.*;
import javax.swing.*;

/** Real parsing and filtering contracts, including later-page matches and incomplete failures. */
public final class PhotoFiltersTest {
  private PhotoFiltersTest() {}

  static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }

  static Photo photo(String id, String scene, Set<String> types) {
    return new Photo(id, "tester", "", "", "", "", "", "", null, null, "tester", scene, types);
  }

  static byte[] page(String oid, String cursor, boolean manifest, int total) throws Exception {
    String filter =
        new String(
            PhotoFiltersTest.class
                .getResourceAsStream("/data/photo-filter-manifest.json")
                .readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8);
    return ("{\"version\":\"osm_overlay_v1\",\"pagination\":{\"next_cursor\":"
            + (cursor.isEmpty() ? "null" : "\"" + cursor + "\"")
            + "},"
            + (manifest ? "\"photo_filter_manifest\":" + filter + "," : "")
            + "\"place\":{\"fid\":\"fixture\",\"loc\":[8,47],\"image_count\":"
            + total
            + ",\"images\":[{\"oid\":\""
            + oid
            + "\",\"scene_type\":\"indoor\",\"photo_types\":[\"menu\"],\"display_url\":\"https://cdn.fotoshi.com/images/"
            + oid
            + "-640.jpeg\"}]}}")
        .getBytes(java.nio.charset.StandardCharsets.UTF_8);
  }

  public static void main(String[] args) throws Exception {
    org.openstreetmap.josm.spi.preferences.Config.setPreferencesInstance(
        new org.openstreetmap.josm.data.Preferences());
    org.openstreetmap.josm.spi.preferences.Config.setBaseDirectoriesProvider(
        org.openstreetmap.josm.data.preferences.JosmBaseDirectories.getInstance());
    var options = PhotoFilters.bundled();
    var all = PhotoFilters.all(options);
    check(all.size() == 9, "manifest options");
    Photo menu = photo("menu", "indoor", Set.of("menu"));
    Photo unknown = photo("unknown", "mixed", Set.of("future_type"));
    check(PhotoFilters.matches(menu, options, Set.of("menu")), "menu match");
    check(PhotoFilters.matches(menu, options, Set.of("indoor")), "scene match");
    check(!PhotoFilters.matches(menu, options, Set.of("outdoor")), "scene exclusion");
    check(!PhotoFilters.matches(menu, options, Set.of()), "none selected");
    check(PhotoFilters.matches(unknown, options, all), "all retains unknown");
    check(
        PhotoFilters.matches(unknown, options, Set.of("unclassified")),
        "unclassified retains unknown types and mixed scenes");
    check(!PhotoFilters.matches(menu, options, Set.of("unclassified")), "classified excluded");
    check(PhotoFilters.matches(menu, options, Set.of("outdoor", "menu")), "OR multi-select");
    byte[] future =
        new String(page("first", "", true, 1), java.nio.charset.StandardCharsets.UTF_8)
            .replace("\"version\": 1", "\"version\": 2")
            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
    check(
        GalleryPage.parse(future, "fixture").filters() == null,
        "future manifest disables filters without breaking browsing");
    Place place = Place.detail(page("first", "next", true, 2), "fixture");
    var fetched = new ArrayList<String>();
    GalleryLoader loader =
        new GalleryLoader(
            url -> {
              fetched.add(url);
              try {
                return page(
                    url.contains("cursor=") ? "second" : "first",
                    url.contains("cursor=") ? "" : "next",
                    true,
                    2);
              } catch (Exception e) {
                throw new java.io.IOException(e);
              }
            });
    var complete = loader.complete(place);
    check(fetched.size() == 2 && complete.photos().size() == 2, "all pages collected");
    check(complete.photos().get(1).photoTypes().contains("menu"), "later-page types parsed");
    check(complete.photos().stream().allMatch(p -> p.sceneType().equals("indoor")), "scene parsed");
    for (int mode = 0; mode < 4; mode++) {
      final int fault = mode;
      GalleryLoader broken =
          new GalleryLoader(
              url -> {
                try {
                  if (fault == 3 && url.contains("cursor="))
                    throw new java.io.IOException("network failure");
                  return page(
                      fault == 1 ? "duplicate" : url.contains("cursor=") ? "second" : "first",
                      fault == 0 || fault == 1 || fault == 3 ? "loop" : "",
                      fault != 2,
                      2);
                } catch (Exception e) {
                  throw new java.io.IOException(e);
                }
              });
      try {
        broken.complete(place);
        throw new AssertionError("Partial/invalid gallery accepted: " + mode);
      } catch (java.io.IOException expected) {
      }
    }
    try {
      PhotoFilters.parse(Json.createObjectBuilder().add("version", 2).build());
      throw new AssertionError("Unknown manifest version accepted");
    } catch (IllegalArgumentException expected) {
    }
    SwingUtilities.invokeAndWait(
        () -> {
          var button = new GalleryFilterButton();
          check(!button.isEnabled(), "disabled before data");
          button.configure(options, true);
          check(button.isEnabled() && !button.active(), "all selected by default");
          button.selection(Set.of("menu"));
          check(button.active(), "active state");
          button.configure(options, true);
          check(!button.active(), "place reset");
          check(button.getIcon().getIconWidth() == 18, "native JOSM funnel icon");
          PhotoCanvas canvas = new PhotoCanvas();
          canvas.setOverlayAction(button);
          for (var size :
              java.util.List.of(
                  new java.awt.Dimension(180, 160), new java.awt.Dimension(460, 350))) {
            canvas.setSize(size);
            canvas.doLayout();
            var stack = button.getParent();
            stack.doLayout();
            check(
                SwingUtilities.isDescendingFrom(button, canvas)
                    && new java.awt.Rectangle(size)
                        .contains(
                            SwingUtilities.convertRectangle(stack, button.getBounds(), canvas)),
                "Filter stays inside the photo at docked and floating widths");
            var fit = stack.getComponent(1);
            check(
                stack.getComponent(0) == button
                    && button.getX() == fit.getX()
                    && button.getY() + button.getHeight() < fit.getY(),
                "Funnel sits directly ABOVE fit, sharing the same vertical stack");
          }
          canvas.setPlaceholder("No photos match these filters");
          check(button.isEnabled(), "Filter remains available to recover from an empty result");
          check(
              button.getAccessibleContext().getAccessibleName().equals("Filter photos"),
              "accessible name");
        });
    System.out.println(
        "PHOTO_FILTERS_TEST_PASS: manifest, metadata, OR/unclassified, complete pagination,"
            + " duplicate/cursor/failure rejection, reset and accessibility");
  }
}
