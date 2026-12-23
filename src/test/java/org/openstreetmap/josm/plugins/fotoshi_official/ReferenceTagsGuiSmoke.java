// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.command.ChangePropertyCommand;
import org.openstreetmap.josm.data.UndoRedoHandler;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.layer.OsmDataLayer;

/** Native viewer source/refresh check using synthetic local OSM data; no API calls. */
public final class ReferenceTagsGuiSmoke {
  private ReferenceTagsGuiSmoke() {}

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(250);
                PhotoViewer[] viewer = new PhotoViewer[1];
                SwingUtilities.invokeAndWait(
                    () -> {
                      Node node = new Node(123, 1);
                      node.setCoor(new LatLon(47, 8));
                      node.put("name", "Local OSM bench");
                      node.put("amenity", "bench");
                      node.put("addr:street", "Not a preset tag");
                      DataSet data = new DataSet();
                      data.addPrimitive(node);
                      MainApplication.getLayerManager()
                          .addLayer(new OsmDataLayer(data, "Local source fixture", null));
                      Place cached =
                          new Place(
                              "fixture",
                              node.getCoor(),
                              "n123",
                              "",
                              "Stale API name",
                              "Stale API category",
                              0,
                              Place.Source.OSM,
                              List.of(),
                              Map.of("amenity", "cafe"));
                      viewer[0] = new PhotoViewer();
                      set(viewer[0], "selectedPlace", cached);
                      MappingPanel mapping = (MappingPanel) get(viewer[0], "mapping");
                      mapping.refresh();
                      viewer[0].show();
                      Photo photo =
                          new Photo(
                              "fixture-photo",
                              "strabo",
                              "2026-11-26",
                              "day",
                              "CC-BY-4.0",
                              "",
                              "",
                              "",
                              node.getCoor(),
                              null,
                              "strabo");
                      set(viewer[0], "selectedPhoto", photo);
                      set(viewer[0], "gallery", List.of(photo));
                      try {
                        var method =
                            PhotoViewer.class.getDeclaredMethod("photoCredit", Photo.class);
                        method.setAccessible(true);
                        method.invoke(viewer[0], photo);
                      } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                      }
                      java.awt.image.BufferedImage image =
                          new java.awt.image.BufferedImage(
                              800, 500, java.awt.image.BufferedImage.TYPE_INT_RGB);
                      Graphics2D graphics = image.createGraphics();
                      graphics.setColor(new Color(0x586750));
                      graphics.fillRect(0, 0, 800, 500);
                      graphics.setColor(Color.WHITE);
                      graphics.setFont(new Font("SansSerif", Font.PLAIN, 26));
                      graphics.drawString("Synthetic photo fixture", 240, 250);
                      graphics.dispose();
                      viewer[0].canvas.setImage(image);
                      ((JLabel) get(viewer[0], "notice")).setVisible(false);
                      JButton thumbnail =
                          new JButton(
                              new ImageIcon(image.getScaledInstance(64, 40, Image.SCALE_SMOOTH)));
                      thumbnail.setBorder(BorderFactory.createLineBorder(new Color(0xF24E1E), 3));
                      ((JPanel) get(viewer[0], "strip")).add(thumbnail);

                      JButton photographer = (JButton) get(viewer[0], "photographer");
                      check(
                          photographer.isVisible()
                              && photographer.getText().equals("@strabo")
                              && photographer
                                  .getToolTipText()
                                  .equals("https://fotoshi.com/user/strabo"),
                          "Current photographer links to canonical profile");
                      JLabel count = (JLabel) get(viewer[0], "galleryCount");
                      check(count.getText().equals("Photo 1 of 1"), "Single current photo count");

                      JLabel title = (JLabel) get(viewer[0], "title");
                      PresetLabel category = (PresetLabel) get(viewer[0], "category");
                      check(
                          title.getText().equals("Local OSM bench"), "Heading uses local OSM name");
                      check(
                          category.getText().contains("amenity=bench")
                              && !category.getText().contains("addr:"),
                          "Local preset tags only");
                      UndoRedoHandler.getInstance()
                          .add(
                              new ChangePropertyCommand(
                                  List.of(node), "name", "Pending local edit"));
                      mapping.refresh();
                      check(
                          title.getText().equals("Pending local edit"),
                          "Pending edit refreshes heading");
                      UndoRedoHandler.getInstance().undo();
                      mapping.refresh();
                      check(
                          title.getText().equals("Local OSM bench"),
                          "Undo refreshes source metadata");
                    });
                Thread.sleep(800);
                Path output =
                    Path.of(
                        System.getProperty("fotoshi.screenshots", ".cache/reference-source-shots"));
                Files.createDirectories(output);
                ImageIO.write(
                    new Robot().createScreenCapture(new Rectangle(0, 0, 1440, 1000)),
                    "png",
                    output.resolve("local-osm-source.png").toFile());
                SwingUtilities.invokeAndWait(
                    () -> {
                      JLabel title = (JLabel) get(viewer[0], "title");
                      check(title.getFont().getSize2D() == 14f, "Compact named heading");
                      Place selected = (Place) get(viewer[0], "selectedPlace");
                      var object =
                          ReferenceTags.object(
                              selected, MainApplication.getLayerManager().getEditDataSet());
                      object.remove("name");
                      ((MappingPanel) get(viewer[0], "mapping")).refresh();
                      check(!title.isVisible(), "Unnamed category is not repeated as title");
                      JTextField credit = (JTextField) get(viewer[0], "credit");
                      JLabel count = (JLabel) get(viewer[0], "galleryCount");
                      check(
                          Math.abs(credit.getLocationOnScreen().y - count.getLocationOnScreen().y)
                                  < 4
                              && count.getLocationOnScreen().x > credit.getLocationOnScreen().x,
                          "Credits left and count right on one line");
                    });
                Thread.sleep(300);
                ImageIO.write(
                    new Robot().createScreenCapture(new Rectangle(0, 0, 1440, 1000)),
                    "png",
                    output.resolve("compact-unnamed-viewer.png").toFile());
                JDialog window = (JDialog) get(viewer[0], "dialog");
                SwingUtilities.invokeAndWait(
                    () -> {
                      MappingPanel mapping = (MappingPanel) get(viewer[0], "mapping");
                      Component[] rows = {
                        (Component) get(viewer[0], "enlarge"),
                        (Component) get(viewer[0], "zoomPlace"),
                        (Component) get(mapping, "fotoshi"),
                        (Component) get(mapping, "attach"),
                        (Component) get(viewer[0], "report"),
                        (Component) get(viewer[0], "simplifyMap")
                      };
                      for (int i = 1; i < rows.length; i++)
                        check(
                            rows[i].getLocationOnScreen().y > rows[i - 1].getLocationOnScreen().y,
                            "Requested action row order");
                    });

                ImageIO.write(
                    new Robot()
                        .createScreenCapture(
                            new Rectangle(window.getLocationOnScreen(), window.getSize())),
                    "png",
                    output.resolve("compact-viewer-window.png").toFile());
                SwingUtilities.invokeAndWait(
                    () ->
                        checkButtons(
                            window, new Rectangle(window.getLocationOnScreen(), window.getSize())));
                SwingUtilities.invokeAndWait(() -> window.setSize(360, 860));
                Thread.sleep(400);
                SwingUtilities.invokeAndWait(
                    () ->
                        checkButtons(
                            window, new Rectangle(window.getLocationOnScreen(), window.getSize())));
                SwingUtilities.invokeAndWait(() -> viewer[0].destroy());
                System.out.println(
                    "REFERENCE_TAGS_GUI_PASS: local OSM heading/preset, pending edits and Undo; no"
                        + " Fotoshi API request");
                System.exit(0);
              } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
              }
            },
            "reference-source-proof")
        .start();
    MainApplication.main(args);
  }

  private static void checkButtons(Container parent, Rectangle bounds) {
    for (Component component : parent.getComponents()) {
      if (component instanceof JButton button && button.isShowing())
        check(
            bounds.contains(new Rectangle(button.getLocationOnScreen(), button.getSize())),
            "Visible button is contained: " + button.getText());
      if (component instanceof Container child) checkButtons(child, bounds);
    }
  }

  private static Object get(Object object, String name) {
    try {
      var field = object.getClass().getDeclaredField(name);
      field.setAccessible(true);
      return field.get(object);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private static void set(Object object, String name, Object value) {
    try {
      var field = object.getClass().getDeclaredField(name);
      field.setAccessible(true);
      field.set(object, value);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
