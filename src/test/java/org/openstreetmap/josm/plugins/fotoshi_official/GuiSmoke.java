// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.gui.MainApplication;

/** Real installed-JAR place→photos flow; no STAC sample or nearest-photo substitutions. */
public final class GuiSmoke {
  private GuiSmoke() {}

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(500);
                SwingUtilities.invokeAndWait(
                    () -> {
                      MainApplication.getMainFrame().setBounds(10, 10, 1420, 880);
                      MainApplication.getMap()
                          .mapView
                          .zoomTo(new Bounds(47.3596, 8.5209, 47.3611, 8.5233));
                      activate();
                    });
                Thread.sleep(15000);
                Path out = Path.of(System.getProperty("fotoshi.screenshots", ".cache/screenshots"));
                Files.createDirectories(out);
                SwingUtilities.invokeAndWait(
                    () -> {
                      activate();
                      if (MainApplication.getLayerManager()
                              .getLayersOfType(CoverageLayer.class)
                              .size()
                          != 1) throw new AssertionError("Duplicate layer");
                      var sources =
                          layer().places().stream()
                              .map(Place::source)
                              .collect(java.util.stream.Collectors.toSet());
                      if (!sources.containsAll(
                          java.util.Set.of(
                              Place.Source.OSM, Place.Source.OVERTURE, Place.Source.FOTOSHI)))
                        throw new AssertionError(
                            "Live viewport must contain OSM, Overture and UGP examples: "
                                + sources);
                    });
                capture(out.resolve("01-place-sources.png"));
                if (Boolean.getBoolean("fotoshi.mapOnly")) {
                  SwingUtilities.invokeAndWait(
                      () -> {
                        try {
                          var field = CoverageLayer.class.getDeclaredField("legendToggle");
                          field.setAccessible(true);
                          JButton toggle = (JButton) field.get(layer());
                          Container panel = toggle.getParent();
                          int expandedHeight = panel.getHeight();
                          toggle.doClick();
                          if (panel.getHeight() >= expandedHeight)
                            throw new AssertionError("Legend did not collapse");
                          toggle.doClick();
                          if (panel.getHeight() != expandedHeight)
                            throw new AssertionError("Legend did not expand");
                          layer().setVisible(false);
                          if (panel.isVisible())
                            throw new AssertionError("Legend survived hiding layer");
                          layer().setVisible(true);
                          if (!panel.isVisible())
                            throw new AssertionError("Legend did not return with layer");
                          Rectangle bounds =
                              new Rectangle(
                                  0,
                                  0,
                                  MainApplication.getMap().mapView.getWidth(),
                                  MainApplication.getMap().mapView.getHeight());
                          if (!bounds.contains(panel.getBounds()))
                            throw new AssertionError("Legend outside map");
                        } catch (ReflectiveOperationException error) {
                          throw new AssertionError(error);
                        }
                      });
                  SwingUtilities.invokeAndWait(
                      () -> {
                        try {
                          viewer().show();
                          var field = PhotoViewer.class.getDeclaredField("simplifyMap");
                          field.setAccessible(true);
                          JToggleButton button = (JToggleButton) field.get(viewer());
                          var action = MainApplication.getMenu().wireFrameToggleAction;
                          boolean original = action.isSelected();
                          if (button.isSelected() != original)
                            throw new AssertionError("Initial wireframe state mismatch");
                          button.doClick();
                          if (action.isSelected() == original
                              || button.isSelected() != action.isSelected())
                            throw new AssertionError("Viewer did not toggle native wireframe");
                          var root = SwingUtilities.getRootPane(button);
                          var key = action.getShortcut().getKeyStroke();
                          if (key != null
                              && root.getActionMap()
                                      .get(
                                          root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                                              .get(key))
                                  != action)
                            throw new AssertionError(
                                "Viewer shortcut is not bound to native action");
                        } catch (ReflectiveOperationException error) {
                          throw new AssertionError(error);
                        }
                      });
                  Thread.sleep(1000);
                  capture(out.resolve("02-simplified-map-viewer.png"));
                  SwingUtilities.invokeAndWait(
                      () -> {
                        var action = MainApplication.getMenu().wireFrameToggleAction;
                        action.actionPerformed(
                            new java.awt.event.ActionEvent(MainApplication.getMap(), 0, "test"));
                        try {
                          var field = PhotoViewer.class.getDeclaredField("simplifyMap");
                          field.setAccessible(true);
                          if (((JToggleButton) field.get(viewer())).isSelected()
                              != action.isSelected())
                            throw new AssertionError("Native toggle did not synchronize viewer");
                        } catch (ReflectiveOperationException error) {
                          throw new AssertionError(error);
                        }
                      });
                  System.out.println(
                      "MAP_SMOKE_PASS: live three-source overlay; native wireframe toggle, shortcut"
                          + " binding and bidirectional state");
                  System.exit(0);
                }
                click("7GLFbQLXZKEjjCDOox");
                waitPhoto("7GLFbQLXZKEjjCDOox");
                capture(out.resolve("02-overture-place-photos.png"));
                click("4n68PA4rksJPFPxzux");
                waitPhoto("4n68PA4rksJPFPxzux");
                capture(out.resolve("03-ugp-place-photos.png"));
                SwingUtilities.invokeAndWait(
                    () -> {
                      MainApplication.getMap()
                          .mapView
                          .zoomTo(new Bounds(47.3598, 8.5159, 47.3613, 8.5185));
                      var data = MainApplication.getLayerManager().getEditDataSet();
                      data.setSelected(
                          data.getPrimitiveById(
                              1842297631L, org.openstreetmap.josm.data.osm.OsmPrimitiveType.NODE));
                    });
                waitPhoto("Lcc0B93uAAm2kRDSex");
                capture(out.resolve("04-osm-selection-photos.png"));
                SwingUtilities.invokeAndWait(
                    () -> {
                      for (Window window : Window.getWindows())
                        if (window instanceof JDialog d
                            && d.getTitle().equals("Fotoshi | Place Photos")) {
                          JButton report = findButton(d.getContentPane(), "Report…");
                          if (report == null || !report.isEnabled())
                            throw new AssertionError("Report button missing or disabled");
                          report.doClick();
                          var path = MenuSelectionManager.defaultManager().getSelectedPath();
                          if (path.length == 0) throw new AssertionError("Report choices not open");
                        }
                    });
                Thread.sleep(300);
                capture(out.resolve("06-report-menu.png"));
                SwingUtilities.invokeAndWait(
                    () -> MenuSelectionManager.defaultManager().clearSelectedPath());
                SwingUtilities.invokeAndWait(
                    () -> {
                      JButton reload = viewerButton("Reload");
                      if (reload == null || reload.isVisible())
                        throw new AssertionError(
                            "Reload should be hidden after successful loading");
                      try {
                        var generation = PhotoViewer.class.getDeclaredField("generation");
                        generation.setAccessible(true);
                        var error =
                            PhotoViewer.class.getDeclaredMethod("error", long.class, String.class);
                        error.setAccessible(true);
                        error.invoke(
                            viewer(),
                            generation.getLong(viewer()),
                            "Photo loading failed. Use Reload to try again.");
                      } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                      }
                    });
                SwingUtilities.invokeAndWait(
                    () -> {
                      if (!viewerButton("Reload").isVisible())
                        throw new AssertionError("Loading failure must reveal Reload");
                    });
                capture(out.resolve("07-load-failure-reload.png"));
                SwingUtilities.invokeAndWait(
                    () -> {
                      viewerButton("Reload").doClick();
                      if (viewerButton("Reload").isVisible())
                        throw new AssertionError("Reload must hide while reloading");
                    });
                waitPhoto("Lcc0B93uAAm2kRDSex");
                SwingUtilities.invokeAndWait(
                    () -> {
                      if (viewerButton("Reload").isVisible())
                        throw new AssertionError("Reload remained after recovery");
                    });
                SwingUtilities.invokeAndWait(
                    () -> {
                      var data = MainApplication.getLayerManager().getEditDataSet();
                      data.getNodes().stream()
                          .filter(n -> layer().forOsm("n" + n.getUniqueId()) == null)
                          .findFirst()
                          .ifPresent(data::setSelected);
                    });
                Thread.sleep(500);
                SwingUtilities.invokeAndWait(
                    () -> {
                      if (!viewer().selectedPlaceId().equals("Lcc0B93uAAm2kRDSex"))
                        throw new AssertionError("Unrelated selection replaced reference");
                      layer().setVisible(false);
                    });
                Thread.sleep(500);
                capture(out.resolve("05-hidden-coverage-viewer-preserved.png"));
                SwingUtilities.invokeAndWait(
                    () -> {
                      long count =
                          java.util.Arrays.stream(Window.getWindows())
                              .filter(
                                  w ->
                                      w instanceof JDialog d
                                          && d.getTitle().equals("Fotoshi | Place Photos")
                                          && d.isVisible())
                              .count();
                      if (count != 1) throw new AssertionError("Viewer lost or duplicated");
                      var layer = layer();
                      layer.setVisible(true);
                      layer.setOpacity(0);
                      layer.setOpacity(.55);
                      layer.retry();
                      MainApplication.getLayerManager().removeLayer(layer);
                    });
                Thread.sleep(9000);
                SwingUtilities.invokeAndWait(
                    () -> {
                      if (!MainApplication.getLayerManager()
                          .getLayersOfType(CoverageLayer.class)
                          .isEmpty()) throw new AssertionError("Layer resurrected");
                    });
                manyPhotos(out);
                textExtraction(out);
                System.out.println(
                    "GUI_SMOKE_PASS: live Overture/UGP map clicks→exact FID photos; editable OSM"
                        + " selection→place photos; three source classes; preserved reference;"
                        + " singleton/native controls/removal");
                System.exit(0);
              } catch (Throwable e) {
                e.printStackTrace();
                System.exit(1);
              }
            },
            "fotoshi-smoke-driver")
        .start();
    MainApplication.main(args);
  }

  static void manyPhotos(Path out) throws Exception {
    String fid = "Fl0miC0nO3wuu7Wkex";
    Place expected = Place.detail(Network.get(Place.BASE + "/places/" + fid, null, 2_000_000), fid);
    if (expected.photoCount() <= 5 || expected.photos().size() <= 5)
      throw new AssertionError("Many-photo fixture no longer has multiple pages");
    org.openstreetmap.josm.data.osm.DataSet data;
    try (var stream = Files.newInputStream(Path.of(".cache/goldau-church.osm"))) {
      data =
          org.openstreetmap.josm.io.OsmReader.parseDataSet(
              stream, org.openstreetmap.josm.gui.progress.NullProgressMonitor.INSTANCE);
    }
    SwingUtilities.invokeAndWait(
        () -> {
          MainApplication.getLayerManager()
              .addLayer(
                  new org.openstreetmap.josm.gui.layer.OsmDataLayer(data, "Goldau church", null));
          MainApplication.getMap().mapView.zoomTo(new Bounds(47.0457, 8.5438, 47.0475, 8.5461));
          activate();
        });
    boolean found = false;
    for (int i = 0; i < 80; i++) {
      boolean[] ready = {false};
      SwingUtilities.invokeAndWait(() -> ready[0] = layer().forOsm("w204264234") != null);
      if (ready[0]) {
        found = true;
        break;
      }
      Thread.sleep(250);
    }
    if (!found) throw new AssertionError("Many-photo place missing from live tiles");
    SwingUtilities.invokeAndWait(
        () ->
            data.setSelected(
                data.getPrimitiveById(
                    204264234L, org.openstreetmap.josm.data.osm.OsmPrimitiveType.WAY)));
    waitPhoto(fid);
    SwingUtilities.invokeAndWait(
        () -> {
          if (!viewerButton("Extract text").isVisible())
            throw new AssertionError("Extract text label missing");
          assertThumbnailRow();
        });
    capture(out.resolve("08-many-photos-first-page.png"));
    SwingUtilities.invokeAndWait(
        () -> {
          viewerButton("›").doClick();
          for (Window window : Window.getWindows())
            if (window instanceof JDialog dialog
                && dialog.getTitle().equals("Fotoshi | Place Photos")) {
              JButton sixth = findAccessibleButton(dialog.getContentPane(), "Photo 6");
              if (sixth == null) throw new AssertionError("Second thumbnail page unavailable");
              sixth.doClick();
            }
        });
    waitPhoto(fid);
    SwingUtilities.invokeAndWait(
        () -> {
          if (!expected.photos().get(5).id().equals(viewer().displayedPhotoId()))
            throw new AssertionError("Wrong photo after paging");
          assertThumbnailRow();
        });
    capture(out.resolve("09-many-photos-second-page.png"));
    SwingUtilities.invokeAndWait(
        () -> {
          viewerButton("Zoom to place").doClick();
          var way =
              (org.openstreetmap.josm.data.osm.Way)
                  data.getPrimitiveById(
                      204264234L, org.openstreetmap.josm.data.osm.OsmPrimitiveType.WAY);
          var bounds = MainApplication.getMap().mapView.getRealBounds();
          for (var node : way.getNodes())
            if (!bounds.contains(node.getCoor()))
              throw new AssertionError("Place zoom clipped polygon");
          if (!data.getSelected().contains(way))
            throw new AssertionError("Zoom changed edit selection");
        });
    Thread.sleep(700);
    capture(out.resolve("10-zoom-to-place.png"));
    SwingUtilities.invokeAndWait(
        () -> {
          JButton zoom = viewerButton("Zoom to photo");
          if (!zoom.isEnabled())
            throw new AssertionError("Recorded photo location should enable zoom");
          zoom.doClick();
          var map = MainApplication.getMap().mapView;
          var center = map.getLatLon(map.getWidth() / 2, map.getHeight() / 2);
          if (center.greatCircleDistance(expected.photos().get(5).location()) > 2)
            throw new AssertionError("Photo zoom did not use selected photo location");
        });
    Thread.sleep(700);
    capture(out.resolve("11-zoom-to-photo.png"));
    GalleryPage first =
        GalleryPage.parse(Network.get(Place.BASE + "/places/" + fid, null, 2_000_000), fid);
    if (first.nextCursor().isEmpty())
      throw new AssertionError("Fixture must cross server page boundary");
    GalleryPage second =
        GalleryPage.parse(
            Network.get(
                Place.BASE + "/places/" + fid + "?cursor=" + first.nextCursor(), null, 2_000_000),
            fid);
    if (first.place().photos().size() + second.place().photos().size() != expected.photoCount()
        || !second.nextCursor().isEmpty())
      throw new AssertionError("Exact complete gallery not returned");
    var ids = new java.util.HashSet<String>();
    for (Photo photo : first.place().photos())
      if (!ids.add(photo.id())) throw new AssertionError("Duplicate photo");
    for (Photo photo : second.place().photos())
      if (!ids.add(photo.id())) throw new AssertionError("Duplicate photo across pages");
    SwingUtilities.invokeAndWait(
        () -> {
          for (int i = 0; i < 5; i++) viewerButton("›").doClick();
        });
    waitPhoto(fid);
    SwingUtilities.invokeAndWait(
        () -> {
          if (!viewer().displayedPhotoId().equals(second.place().photos().getFirst().id()))
            throw new AssertionError("Wrong photo after fetching next server page");
        });
    capture(out.resolve("13-gallery-past-30.png"));
    SwingUtilities.invokeAndWait(
        () -> {
          viewerButton("›").doClick();
          viewerButton("›").doClick();
          JButton last = null;
          for (Window window : Window.getWindows())
            if (window instanceof JDialog d && d.getTitle().equals("Fotoshi | Place Photos"))
              last = findAccessibleButton(d.getContentPane(), "Photo " + expected.photoCount());
          if (last == null) throw new AssertionError("Final photo missing");
          last.doClick();
        });
    waitPhoto(fid);
    SwingUtilities.invokeAndWait(
        () -> {
          if (!viewer().displayedPhotoId().equals(second.place().photos().getLast().id()))
            throw new AssertionError("Final photo identity mismatch");
        });
    capture(out.resolve("14-complete-gallery.png"));
    SwingUtilities.invokeAndWait(
        () -> {
          for (int i = 0; i < 3; i++) viewerButton("‹").doClick();
        });
    waitPhoto(fid);
    SwingUtilities.invokeAndWait(
        () -> {
          if (!viewer().displayedPhotoId().equals(first.place().photos().get(25).id()))
            throw new AssertionError("Back across server pages failed");
        });
    System.out.println(
        "MANY_PHOTOS_PASS: "
            + expected.photos().size()
            + " loaded of "
            + expected.photoCount()
            + " total; paged thumbnails; exact photo; fitted polygon; recorded photo zoom");
  }

  static void textExtraction(Path out) throws Exception {
    String fid = "FSEV1hHoFAuCsga5ex", photoId = "0bwUrKwuZo7Rh0npG1wsNEfu";
    Place place = Place.detail(Network.get(Place.BASE + "/places/" + fid, null, 2_000_000), fid);
    Photo photo =
        place.photos().stream().filter(p -> p.id().equals(photoId)).findFirst().orElseThrow();
    SwingUtilities.invokeAndWait(() -> viewer().place(place));
    waitPhoto(fid);
    SwingUtilities.invokeAndWait(
        () -> {
          try {
            var display = PhotoViewer.class.getDeclaredMethod("display", Photo.class);
            display.setAccessible(true);
            display.invoke(viewer(), photo);
          } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
          }
        });
    waitPhoto(fid);
    SwingUtilities.invokeAndWait(
        () -> {
          PhotoCanvas canvas = viewer().canvas;
          try {
            var field = PhotoCanvas.class.getDeclaredField("image");
            field.setAccessible(true);
            var image = (java.awt.image.BufferedImage) field.get(canvas);
            var bounds =
                PhotoCanvas.imageBounds(
                    canvas.getWidth(), canvas.getHeight(), image.getWidth(), image.getHeight());
            viewerButton("Extract text").doClick();
            if (viewerButton("Extract text").isEnabled())
              throw new AssertionError("Extraction requires a selection");
            double x = .5311562538146972,
                y = .10808435852372583,
                w = .26737499237060547,
                h = .09314586994727592;
            int x1 = (int) Math.round(bounds.x + x * bounds.width),
                y1 = (int) Math.round(bounds.y + y * bounds.height);
            int x2 = (int) Math.round(bounds.x + (x + w) * bounds.width),
                y2 = (int) Math.round(bounds.y + (y + h) * bounds.height);
            canvas.dispatchEvent(
                new MouseEvent(
                    canvas,
                    MouseEvent.MOUSE_PRESSED,
                    System.currentTimeMillis(),
                    0,
                    x1,
                    y1,
                    1,
                    false,
                    MouseEvent.BUTTON1));
            canvas.dispatchEvent(
                new MouseEvent(
                    canvas,
                    MouseEvent.MOUSE_DRAGGED,
                    System.currentTimeMillis(),
                    MouseEvent.BUTTON1_DOWN_MASK,
                    x2,
                    y2,
                    1,
                    false,
                    MouseEvent.BUTTON1));
            if (!viewerButton("Extract text").isEnabled())
              throw new AssertionError("Extract text disabled on public image");
            viewerButton("Extract text").doClick();
          } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
          }
        });
    boolean ready = false;
    for (int i = 0; i < 100; i++) {
      boolean[] found = {false};
      SwingUtilities.invokeAndWait(
          () -> {
            for (Window window : Window.getWindows())
              if (window instanceof JDialog dialog
                  && dialog.getTitle().equals("Extracted text")
                  && dialog.isVisible()) found[0] = true;
          });
      if (found[0]) {
        ready = true;
        break;
      }
      Thread.sleep(400);
    }
    if (!ready) throw new AssertionError("Native text extraction result did not open");
    capture(out.resolve("12-extracted-text.png"));
    SwingUtilities.invokeAndWait(
        () -> {
          for (Window window : Window.getWindows())
            if (window instanceof JDialog dialog
                && dialog.getTitle().equals("Extracted text")
                && dialog.isVisible()) {
              if (!textContent(dialog.getContentPane()).contains("RIGI"))
                throw new AssertionError("Expected readable sign text absent");
              dialog.dispose();
            }
        });
    System.out.println(
        "TEXT_EXTRACTION_PASS: exact public photo, user-drawn crop, supported desktop proxy,"
            + " selectable result; no tag changes");
  }

  static String textContent(Container root) {
    StringBuilder result = new StringBuilder();
    for (Component component : root.getComponents()) {
      if (component instanceof JTextArea area) result.append(area.getText());
      if (component instanceof Container child) result.append(textContent(child));
    }
    return result.toString();
  }

  static void assertThumbnailRow() {
    for (Window window : Window.getWindows())
      if (window instanceof JDialog d && d.getTitle().equals("Fotoshi | Place Photos")) {
        JButton button = findAccessibleButton(d.getContentPane(), "Photo 1");
        if (button == null) button = findAccessibleButton(d.getContentPane(), "Photo 6");
        if (button == null) throw new AssertionError("Missing thumbnail buttons");
        Container strip = button.getParent();
        int y = button.getY();
        for (Component c : strip.getComponents())
          if (c.isVisible() && (c.getY() != y || c.getX() + c.getWidth() > strip.getWidth()))
            throw new AssertionError("Thumbnail controls wrapped/clipped");
      }
  }

  static JButton findAccessibleButton(Container root, String name) {
    for (Component c : root.getComponents()) {
      if (c instanceof JButton button
          && name.equals(button.getAccessibleContext().getAccessibleName())) return button;
      if (c instanceof Container container) {
        JButton found = findAccessibleButton(container, name);
        if (found != null) return found;
      }
    }
    return null;
  }

  static CoverageLayer layer() {
    return MainApplication.getLayerManager().getLayersOfType(CoverageLayer.class).getFirst();
  }

  static PhotoViewer viewer() {
    try {
      var field = FotoshiPlugin.class.getDeclaredField("viewer");
      field.setAccessible(true);
      return (PhotoViewer)
          field.get(org.openstreetmap.josm.plugins.PluginHandler.getPlugin("fotoshi_official"));
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  static void activate() {
    var menu = MainApplication.getMenu().imageryMenu;
    for (int i = 0; i < menu.getItemCount(); i++)
      if (menu.getItem(i) != null && "Fotoshi | Place Photos".equals(menu.getItem(i).getText()))
        menu.getItem(i).doClick();
  }

  static void click(String fid) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var place =
              layer().places().stream().filter(p -> p.fid().equals(fid)).findFirst().orElseThrow();
          var map = MainApplication.getMap().mapView;
          Point point = map.getPoint(place.location());
          map.dispatchEvent(
              new MouseEvent(
                  map,
                  MouseEvent.MOUSE_CLICKED,
                  System.currentTimeMillis(),
                  0,
                  point.x,
                  point.y,
                  1,
                  false,
                  MouseEvent.BUTTON1));
          if (!viewer().selectedPlaceId().equals(fid))
            throw new AssertionError(
                "Clicked " + fid + " but selected " + viewer().selectedPlaceId());
          for (Window w : Window.getWindows())
            if (w instanceof JDialog d
                && d.getTitle().equals("Fotoshi | Place Photos")
                && d.isVisible()) d.setBounds(865, 70, 555, 780);
        });
  }

  static void waitPhoto(String fid) throws Exception {
    for (int i = 0; i < 80; i++) {
      boolean[] ready = {false};
      SwingUtilities.invokeAndWait(
          () ->
              ready[0] =
                  viewer().selectedPlaceId().equals(fid)
                      && viewer().displayedPhotoId() != null
                      && viewer().canvas.hasImage());
      if (ready[0]) {
        Thread.sleep(1200);
        return;
      }
      Thread.sleep(250);
    }
    throw new AssertionError("Exact place photo did not load: " + fid);
  }

  static JButton viewerButton(String text) {
    for (Window window : Window.getWindows())
      if (window instanceof JDialog d && d.getTitle().equals("Fotoshi | Place Photos")) {
        JButton result = findButton(d.getContentPane(), text);
        if (result != null) return result;
      }
    return null;
  }

  static JButton findButton(Container root, String text) {
    if (root instanceof JTable table && table.getColumnCount() > 2) {
      for (int row = 0; row < table.getRowCount(); row++) {
        Component renderer =
            table.prepareRenderer(
                table.getCellRenderer(row, table.getColumnCount() - 1),
                row,
                table.getColumnCount() - 1);
        if (renderer instanceof Container container) {
          JButton button = findButton(container, text);
          if (button != null) return button;
        }
      }
    }
    for (Component c : root.getComponents()) {
      if (c instanceof JButton button
          && (text.equals(button.getText())
              || text.equals(button.getAccessibleContext().getAccessibleName()))) return button;
      if (c instanceof Container container) {
        JButton button = findButton(container, text);
        if (button != null) return button;
      }
    }
    return null;
  }

  static void capture(Path path) throws Exception {
    Robot robot = new Robot();
    robot.waitForIdle();
    Thread.sleep(200);
    ImageIO.write(
        robot.createScreenCapture(new Rectangle(10, 10, 1420, 880)), "png", path.toFile());
  }
}
