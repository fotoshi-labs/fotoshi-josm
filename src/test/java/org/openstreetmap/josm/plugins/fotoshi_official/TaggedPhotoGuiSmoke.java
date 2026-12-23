// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.layer.OsmDataLayer;
import org.openstreetmap.josm.plugins.PluginHandler;

/** Explicit photo tags on synthetic objects, with real public galleries; no OSM writes. */
public final class TaggedPhotoGuiSmoke {
  private static final String FIRST = "57ko3vIN5ngtSCUAduTWSmaw";
  private static final String SECOND = "GDicrVY0thmxLyq4FBoI5r2D";
  private static PhotoViewer viewer;
  private static FotoshiPlugin plugin;
  private static DataSet data;
  private static Node tagged, untagged;

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(250);
                SwingUtilities.invokeAndWait(
                    () -> {
                      data = new DataSet();
                      tagged = new Node(new LatLon(0, 0));
                      tagged.put("image:fotoshi", FIRST + ";" + SECOND);
                      untagged = new Node(new LatLon(0, 0.001));
                      data.addPrimitive(tagged);
                      data.addPrimitive(untagged);
                      MainApplication.getLayerManager()
                          .addLayer(new OsmDataLayer(data, "Tagged photo fixture", null));
                      plugin = (FotoshiPlugin) PluginHandler.getPlugin("fotoshi");
                      data.setSelected(tagged);
                    });
                waitFor(FIRST, "4NdoqbLG4bbasdewex");
                JComboBox<?> selector = (JComboBox<?>) field("taggedPhotos");
                SwingUtilities.invokeAndWait(
                    () -> {
                      if (!selector.isVisible() || selector.getItemCount() != 2)
                        throw new AssertionError("Two tagged photos not available");
                      if (((JComponent) field("mapping")).isVisible())
                        throw new AssertionError(
                            "Unrelated gallery must not expose mapping actions");
                    });
                capture("01-legacy-tag-photo.png");
                SwingUtilities.invokeAndWait(() -> selector.setSelectedIndex(1));
                waitFor(SECOND, "RlYJkh5nkgNwtPwZex");
                capture("02-second-tag-other-place.png");
                SwingUtilities.invokeAndWait(() -> data.setSelected(untagged));
                SwingUtilities.invokeAndWait(() -> data.setSelected(tagged));
                waitFor(FIRST, "4NdoqbLG4bbasdewex");
                if (!tagged.get("image:fotoshi").equals(FIRST + ";" + SECOND))
                  throw new AssertionError("OSM tags changed");
                System.out.println(
                    "TAGGED_PHOTO_GUI_PASS: legacy references, exact gallery photos across two"
                        + " places, reselect, no edits");
                System.exit(0);
              } catch (Throwable e) {
                e.printStackTrace();
                System.exit(1);
              }
            },
            "tagged-photo-proof")
        .start();
    MainApplication.main(args);
  }

  private static Object field(String name) {
    try {
      var field = PhotoViewer.class.getDeclaredField(name);
      field.setAccessible(true);
      return field.get(viewer);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private static void waitFor(String photo, String fid) throws Exception {
    for (int i = 0; i < 160; i++) {
      boolean[] found = {false};
      SwingUtilities.invokeAndWait(
          () -> {
            if (viewer == null) {
              try {
                var field = FotoshiPlugin.class.getDeclaredField("viewer");
                field.setAccessible(true);
                viewer = (PhotoViewer) field.get(plugin);
              } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
              }
            }
            found[0] =
                viewer != null
                    && photo.equals(viewer.displayedPhotoId())
                    && fid.equals(viewer.selectedPlaceId())
                    && viewer.canvas.hasImage();
          });
      if (found[0]) return;
      Thread.sleep(250);
    }
    throw new AssertionError("Exact tagged photo not loaded");
  }

  private static void capture(String name) throws Exception {
    Path output = Path.of(System.getProperty("fotoshi.screenshots", ".cache/tagged-photos-proof"));
    Files.createDirectories(output);
    ImageIO.write(
        new Robot().createScreenCapture(new Rectangle(Toolkit.getDefaultToolkit().getScreenSize())),
        "png",
        output.resolve(name).toFile());
  }
}
