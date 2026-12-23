// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.*;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.gui.MainApplication;

/** Native viewer acceptance with explicit synthetic labels; never edits OSM data. */
public final class PhotoFiltersGuiSmoke {
  private PhotoFiltersGuiSmoke() {}

  private static PhotoViewer viewer;
  private static java.util.List<byte[]> pages;

  private static Object field(String name) {
    try {
      var f = PhotoViewer.class.getDeclaredField(name);
      f.setAccessible(true);
      return f.get(viewer);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private static void clickOption(String label) {
    try {
      var f = GalleryFilterButton.class.getDeclaredField("popup");
      f.setAccessible(true);
      JPopupMenu popup = (JPopupMenu) f.get(field("photoFilter"));
      for (Component row : ((JPanel) popup.getComponent(0)).getComponents())
        if (row instanceof JCheckBox box && box.getText().equals(label)) {
          box.doClick();
          return;
        }
      throw new AssertionError("Missing filter option: " + label);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private static void filter(Set<String> selected) {
    try {
      var m = PhotoViewer.class.getDeclaredMethod("filterGallery", Set.class);
      m.setAccessible(true);
      m.invoke(viewer, selected);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
    for (int i = 0; i < 200; i++) {
      boolean[] ready = {false};
      SwingUtilities.invokeAndWait(() -> ready[0] = condition.getAsBoolean());
      if (ready[0]) return;
      Thread.sleep(100);
    }
    throw new AssertionError("Viewer timed out");
  }

  private static void capture(String name) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          try {
            ViewerDock dock = (ViewerDock) field("dock");
            Rectangle bounds = dock.window().getBounds();
            // Include the popup directly below the metadata row.
            bounds.height = Math.min(950, bounds.height + 30);
            ImageIO.write(
                new Robot().createScreenCapture(bounds),
                "png",
                Path.of(".cache/gallery-filter-preview", name + ".png").toFile());
          } catch (Exception e) {
            throw new AssertionError(e);
          }
        });
  }

  public static void main(String[] args) throws Exception {
    JsonObject original =
        Place.read(Files.readAllBytes(Path.of(System.getProperty("fotoshi.fixturePhoto"))))
            .getJsonObject("place");
    JsonObject image = original.getJsonArray("images").getJsonObject(0);
    JsonObject manifest =
        Json.createReader(
                PhotoFiltersGuiSmoke.class.getResourceAsStream("/data/photo-filter-manifest.json"))
            .readObject();
    var responses = new ArrayList<byte[]>();
    for (int page = 0; page < 2; page++) {
      var photos = Json.createArrayBuilder();
      for (int i = page * 6; i < page * 6 + 6; i++)
        photos.add(
            Json.createObjectBuilder(image)
                .add("oid", "fixture" + i)
                .add("fotoshi_url", "https://fotoshi.com/photo/fixture" + i)
                .add("scene_type", i % 2 == 0 ? "indoor" : "outdoor")
                .add(
                    "photo_types",
                    Json.createArrayBuilder().add(i % 3 == 0 ? "menu" : "entrance")));
      JsonObject place =
          Json.createObjectBuilder(original)
              .add("fid", "fixture")
              .add("name", "Photo filter acceptance fixture")
              .add("image_count", 12)
              .add("images", photos)
              .build();
      var cursor = Json.createObjectBuilder();
      if (page == 0) cursor.add("next_cursor", "second");
      else cursor.addNull("next_cursor");
      responses.add(
          Json.createObjectBuilder()
              .add("version", "osm_overlay_v1")
              .add("photo_filter_manifest", manifest)
              .add("pagination", cursor)
              .add("place", place)
              .build()
              .toString()
              .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    pages = java.util.List.copyOf(responses);
    new Thread(
            () -> {
              try {
                waitFor(() -> MainApplication.getMap() != null);
                SwingUtilities.invokeAndWait(
                    () -> {
                      viewer = new PhotoViewer();
                      try {
                        var f = PhotoViewer.class.getDeclaredField("loader");
                        f.setAccessible(true);
                        f.set(
                            viewer,
                            new GalleryLoader(url -> pages.get(url.contains("cursor=") ? 1 : 0)));
                      } catch (Exception e) {
                        throw new AssertionError(e);
                      }
                      viewer.place(Place.detail(pages.get(0), "fixture"));
                      ((ViewerDock) field("dock")).window().setBounds(30, 30, 560, 800);
                    });
                waitFor(
                    () ->
                        ((JLabel) field("galleryCount")).getText().equals("1/12")
                            && viewer.canvas.hasImage());
                SwingUtilities.invokeAndWait(
                    () -> ((GalleryFilterButton) field("photoFilter")).doClick());
                Thread.sleep(300);
                capture("implemented-all");
                SwingUtilities.invokeAndWait(
                    () -> {
                      clickOption("All photos");
                      clickOption("Menu");
                      ((GalleryFilterButton) field("photoFilter")).closePopup();
                    });
                waitFor(
                    () ->
                        ((JLabel) field("galleryCount")).getText().equals("1/4")
                            && viewer.canvas.hasImage());
                SwingUtilities.invokeAndWait(
                    () -> ((GalleryFilterButton) field("photoFilter")).doClick());
                Thread.sleep(300);
                capture("implemented-menu");
                SwingUtilities.invokeAndWait(
                    () -> {
                      ((GalleryFilterButton) field("photoFilter")).closePopup();
                      filter(Set.of());
                    });
                waitFor(() -> ((JLabel) field("galleryCount")).getText().equals("0/0"));
                capture("implemented-empty");
                SwingUtilities.invokeAndWait(
                    () ->
                        filter(
                            PhotoFilters.all(
                                ((GalleryFilterButton) field("photoFilter")).options())));
                waitFor(() -> ((JLabel) field("galleryCount")).getText().equals("1/12"));
                // Failed background collection must keep the gallery and active selection.
                SwingUtilities.invokeAndWait(
                    () -> {
                      try {
                        var complete = PhotoViewer.class.getDeclaredField("completeGallery");
                        complete.setAccessible(true);
                        complete.set(viewer, null);
                        var loader = PhotoViewer.class.getDeclaredField("loader");
                        loader.setAccessible(true);
                        loader.set(
                            viewer,
                            new GalleryLoader(
                                url -> {
                                  throw new java.io.IOException("fixture failure");
                                }));
                      } catch (Exception e) {
                        throw new AssertionError(e);
                      }
                      filter(Set.of("menu"));
                    });
                waitFor(
                    () -> ((JLabel) field("filterStatus")).getText().startsWith("Could not load"));
                SwingUtilities.invokeAndWait(
                    () -> {
                      if (!((JLabel) field("galleryCount")).getText().equals("1/12"))
                        throw new AssertionError("Failure changed gallery");
                      if (((GalleryFilterButton) field("photoFilter")).active())
                        throw new AssertionError("Failure changed filter selection");
                      try {
                        var loader = PhotoViewer.class.getDeclaredField("loader");
                        loader.setAccessible(true);
                        loader.set(
                            viewer,
                            new GalleryLoader(url -> pages.get(url.contains("cursor=") ? 1 : 0)));
                      } catch (Exception e) {
                        throw new AssertionError(e);
                      }
                      viewer.place(Place.detail(pages.getFirst(), "fixture"));
                    });
                waitFor(
                    () ->
                        ((JLabel) field("galleryCount")).getText().equals("1/12")
                            && !((GalleryFilterButton) field("photoFilter")).active()
                            && !((JLabel) field("filterStatus")).isVisible());
                System.out.println(
                    "PHOTO_FILTERS_GUI_PASS: default 1/12, cross-page menu 1/4, no-match 0/0,"
                        + " restore all, failure without changes, place reset, real viewer and"
                        + " popup");
                System.exit(0);
              } catch (Throwable e) {
                e.printStackTrace();
                System.exit(1);
              }
            },
            "filter-gui-acceptance")
        .start();
    MainApplication.main(args);
  }
}
