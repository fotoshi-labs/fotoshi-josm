// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.data.Preferences;
import org.openstreetmap.josm.data.UndoRedoHandler;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.data.preferences.JosmBaseDirectories;
import org.openstreetmap.josm.spi.preferences.Config;

/** Offline native suggestion dialog fixture. No requests, real OSM edits or uploads. */
public final class SuggestionTablePreview {
  private SuggestionTablePreview() {}

  public static void main(String[] args) throws Exception {
    Config.setPreferencesInstance(new Preferences());
    Config.setBaseDirectoriesProvider(JosmBaseDirectories.getInstance());
    org.openstreetmap.josm.data.projection.ProjectionRegistry.setProjection(
        org.openstreetmap.josm.data.projection.Projections.getProjectionByCode("EPSG:3857"));
    SuggestedTagsReview[] review = new SuggestedTagsReview[1];
    Node node = new Node(42, 1);
    node.setCoor(new LatLon(47, 8));
    node.put("name", "Existing example name");
    node.put("payment:cash", "yes");
    DataSet data = new DataSet();
    data.addPrimitive(node);
    var proof =
        List.of(
            new FotoshiSuggestions.Evidence(
                "fixture-photo", "Synthetic sign evidence — check the photo before accepting."));
    var items =
        List.of(
            new FotoshiSuggestions.Item("name", "Example Café", "fpi_osm_attributes_v3", proof),
            new FotoshiSuggestions.Item(
                "website", "https://example.com", "fpi_osm_attributes_v2", proof),
            new FotoshiSuggestions.Item(
                "phone", "+41 41 555 01 23", "fpi_osm_attributes_v2", proof),
            new FotoshiSuggestions.Item(
                "email", "hello@example.com", "fpi_osm_attributes_v2", proof),
            new FotoshiSuggestions.Item("payment:cash", "yes", "fpi_osm_attributes_v2", proof),
            new FotoshiSuggestions.Item("outdoor_seating", "yes", "fpi_osm_attributes_v2", proof),
            new FotoshiSuggestions.Item(
                "building:material", "brick", "fpi_osm_attributes_v2", proof),
            new FotoshiSuggestions.Item(
                "opening_hours", "Monday-Friday 9am-5pm", "fpi_osm_attributes_v2", proof),
            new FotoshiSuggestions.Item(
                "addr:full", "Example Street 12, 6440 Goldau", "fpi_osm_attributes_v2", proof));
    Place place =
        new Place(
            "fixture",
            node.getCoor(),
            "n42",
            "",
            "Example Café",
            "Cafe",
            1,
            Place.Source.OSM,
            List.of(),
            Map.of("amenity", "cafe"),
            OvertureData.empty(),
            Map.of("amenity", "cafe"),
            new FotoshiSuggestions(items, "preview_fixture", ""));
    SwingUtilities.invokeAndWait(
        () -> {
          review[0] = new SuggestedTagsReview(null, () -> place, () -> data, new MappingEdits());
          review[0].open();
        });
    Thread.sleep(500);
    JDialog dialog = null;
    for (Window window : Window.getWindows())
      if (window instanceof JDialog d && d.isVisible()) dialog = d;
    if (dialog == null) throw new AssertionError("Suggestion dialog missing");
    JDialog shown = dialog;
    Path output = Path.of(System.getProperty("fotoshi.screenshots", ".cache/suggestion-table"));
    Files.createDirectories(output);
    Rectangle bounds = new Rectangle(shown.getLocationOnScreen(), shown.getSize());
    ImageIO.write(
        new Robot().createScreenCapture(bounds),
        "png",
        output.resolve("suggestion-table.png").toFile());
    SwingUtilities.invokeAndWait(
        () -> {
          JButton add = GuiSmoke.findButton(shown, "Add");
          if (add == null) throw new AssertionError("Add action missing");
          add.doClick();
          if (!"https://example.com".equals(node.get("website")))
            throw new AssertionError("Wrong tag added");
          JButton added = GuiSmoke.findButton(shown, "Added");
          if (added == null || added.isEnabled())
            throw new AssertionError("Added tag not disabled");
          UndoRedoHandler.getInstance().undo();
          if (node.hasKey("website")) throw new AssertionError("Undo failed");
          review[0].refresh();
          GuiSmoke.findButton(shown, "Copy").doClick();
          try {
            String copied =
                (String)
                    Toolkit.getDefaultToolkit()
                        .getSystemClipboard()
                        .getData(DataFlavor.stringFlavor);
            if (!copied.equals("name=Example Café"))
              throw new AssertionError("Copy changed content");
          } catch (Exception e) {
            throw new AssertionError(e);
          }
          GuiSmoke.findButton(shown, "Details").doClick();
        });
    Thread.sleep(200);
    bounds = new Rectangle(shown.getLocationOnScreen(), shown.getSize());
    ImageIO.write(
        new Robot().createScreenCapture(bounds),
        "png",
        output.resolve("suggestion-table-details.png").toFile());
    SwingUtilities.invokeAndWait(
        () -> {
          GuiSmoke.findButton(shown, "Add").doClick();
          GuiSmoke.findButton(shown, "Close").doClick();
          if (shown.isVisible() || !"https://example.com".equals(node.get("website")))
            throw new AssertionError(
                "Close must retain accepted local edits and dismiss the dialog");
          UndoRedoHandler.getInstance().undo();
          if (node.hasKey("website")) throw new AssertionError("Undo after Close failed");
          review[0].close();
          for (Window window : Window.getWindows()) window.dispose();
        });
    System.out.println(
        "SUGGESTION_TABLE_PREVIEW_PASS: actual dialog, Add/Added, exact copy, Undo and evidence"
            + " details; offline synthetic fixture");
    System.exit(0);
  }
}
