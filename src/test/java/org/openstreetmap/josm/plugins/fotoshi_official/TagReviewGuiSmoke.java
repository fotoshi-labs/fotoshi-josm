// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.data.UndoRedoHandler;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.gui.MainApplication;

/** Real native review modal on explicitly synthetic data; no uploads or OCR calls. */
public final class TagReviewGuiSmoke {
  private static MappingPanel panel;
  private static Place place;
  private static DataSet data;
  private static Path output;

  private TagReviewGuiSmoke() {}

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(250);
                output =
                    Path.of(System.getProperty("fotoshi.screenshots", ".cache/tag-review-proof"));
                Files.createDirectories(output);
                SwingUtilities.invokeAndWait(
                    () -> {
                      data = new DataSet();
                      MainApplication.getLayerManager()
                          .addLayer(
                              new org.openstreetmap.josm.gui.layer.OsmDataLayer(
                                  data, "Synthetic tag review fixture — no upload", null));
                      place =
                          new Place(
                              "review-fixture",
                              new LatLon(46.9956, 8.6069),
                              "",
                              "12345678-1234-1234-1234-123456789abc",
                              "Synthetic optician",
                              "Doctor",
                              1,
                              Place.Source.OVERTURE,
                              List.of(),
                              Map.of(
                                  "healthcare",
                                  "doctor",
                                  "healthcare:speciality",
                                  "ophthalmology"));
                      Photo photo = PhotoPositionsTest.photo("review-photo", place.location(), 0.0);
                      panel = new MappingPanel(() -> place, () -> photo);
                      JFrame host = new JFrame("Synthetic Overture tag review — no uploads");
                      host.add(
                          new JLabel(
                              "Review fixture: edit a value and uncheck reference rows",
                              SwingConstants.CENTER));
                      host.add(panel, BorderLayout.SOUTH);
                      host.setBounds(250, 100, 750, 250);
                      host.setVisible(true);
                    });
                SwingUtilities.invokeLater(
                    () -> GuiSmoke.findButton(panel, "+ Add place to OSM…").doClick());
                waitFor(() -> dialog() != null);
                SwingUtilities.invokeAndWait(
                    () -> {
                      TagReviewTable table = find(dialog(), TagReviewTable.class);
                      check(
                          table != null && table.getRowCount() >= 4,
                          "Native editable table visible");
                      for (int row = 0; row < table.getRowCount(); row++) {
                        String key = String.valueOf(table.getValueAt(row, 1));
                        check(
                            Boolean.valueOf(!key.equals("survey:date"))
                                .equals(table.getValueAt(row, 0)),
                            "Survey date is optional; other candidate rows start checked");
                        if (key.equals("name")) table.setValueAt("Edited optician", row, 2);
                        if (java.util.Set.of("fotoshi", "ref:fotoshi", "ref:gers").contains(key))
                          table.setValueAt(false, row, 0);
                      }
                    });
                capture("01-editable-tag-review.png");
                SwingUtilities.invokeAndWait(() -> GuiSmoke.findButton(dialog(), "OK").doClick());
                waitFor(() -> MappingEdits.target(place, data) != null);
                SwingUtilities.invokeAndWait(
                    () -> {
                      OsmPrimitive created = MappingEdits.target(place, data);
                      check(
                          created.get("name").equals("Edited optician")
                              && !created.hasKey("ref:fotoshi")
                              && !created.hasKey("fotoshi")
                              && !created.hasKey("ref:gers")
                              && !created.hasKey("survey:date"),
                          "Only reviewed checked tags written");
                      check(CoverageLayer.suggestionAdded(place), "Suggestion hidden after add");
                      UndoRedoHandler.getInstance().undo();
                      check(!CoverageLayer.suggestionAdded(place), "Suggestion returns on Undo");
                      UndoRedoHandler.getInstance().redo();
                      check(CoverageLayer.suggestionAdded(place), "Suggestion hidden on Redo");
                      UndoRedoHandler.getInstance().undo();
                      panel.refresh();
                    });
                int[] before = {0};
                Node selected = new Node(new LatLon(0, 0));
                SwingUtilities.invokeAndWait(
                    () -> {
                      selected.put("name", "Selected optician");
                      selected.put("healthcare", "doctor");
                      data.addPrimitive(selected);
                      data.setSelected(selected);
                      before[0] = data.getNodes().size();
                    });
                SwingUtilities.invokeLater(
                    () -> GuiSmoke.findButton(panel, "+ Add place to OSM…").doClick());
                waitFor(() -> dialog() != null);
                SwingUtilities.invokeAndWait(
                    () -> {
                      var targets = find(dialog(), JComboBox.class);
                      check(
                          "Create a new point at the place".equals(targets.getItemAt(0))
                              && targets.getSelectedItem().equals(targets.getItemAt(0)),
                          "Creating a point is the default even with an eligible selection");
                      check(
                          java.util.stream.IntStream.range(1, targets.getItemCount())
                              .anyMatch(i -> targets.getItemAt(i) == selected),
                          "Selected object is the first existing-object option");
                      GuiSmoke.findButton(dialog(), "Cancel").doClick();
                    });
                SwingUtilities.invokeAndWait(
                    () -> {
                      check(
                          data.getNodes().size() == before[0]
                              && MappingEdits.target(place, data) == null,
                          "Cancel makes no edit");
                      panel.close();
                    });
                SwingUtilities.invokeAndWait(
                    () -> {
                      // A flowerbed is next to an unrelated area with its own photo reference.
                      data.clearSelection();
                      Node a = new Node(new LatLon(46.9955, 8.6068));
                      Node b = new Node(new LatLon(46.9957, 8.6068));
                      Node c = new Node(new LatLon(46.9957, 8.6070));
                      for (Node n : List.of(a, b, c)) data.addPrimitive(n);
                      Way park = new Way();
                      park.setNodes(List.of(a, b, c, a));
                      park.put("leisure", "park");
                      park.put("name", "Regional Park");
                      park.put("fotoshi", "old-photo");
                      data.addPrimitive(park);
                      place =
                          new Place(
                              "plant-fixture",
                              new LatLon(46.9956, 8.6069),
                              "",
                              "",
                              "Desert marigold",
                              "Flowerbed",
                              1,
                              Place.Source.FOTOSHI,
                              List.of(),
                              Map.of("landuse", "flowerbed"));
                      panel =
                          new MappingPanel(
                              () -> place,
                              () -> PhotoPositionsTest.photo("plant-photo", place.location(), 0.0));
                      GuiSmoke.findButton(panel, "+ Add place to OSM…");
                    });
                SwingUtilities.invokeLater(
                    () -> GuiSmoke.findButton(panel, "+ Add place to OSM…").doClick());
                waitFor(() -> dialog() != null);
                SwingUtilities.invokeAndWait(
                    () -> {
                      var table = find(dialog(), TagReviewTable.class);
                      var targets = find(dialog(), JComboBox.class);
                      check(
                          !(targets.getSelectedItem() instanceof OsmPrimitive),
                          "Nearby park is not selected");
                      for (int row = 0; row < table.getRowCount(); row++) {
                        if ("landuse".equals(table.getValueAt(row, 1)))
                          table.setValueAt(false, row, 0);
                        if ("survey:date".equals(table.getValueAt(row, 1)))
                          table.setValueAt(true, row, 0);
                      }
                      table.addTag();
                      int row = table.getRowCount() - 1;
                      table.setValueAt("natural", row, 1);
                      table.setValueAt("plant", row, 2);
                    });
                waitFor(
                    () ->
                        "Create a new point at the place"
                            .equals(find(dialog(), JComboBox.class).getSelectedItem()));
                capture("02-plant-correction.png");
                SwingUtilities.invokeAndWait(() -> GuiSmoke.findButton(dialog(), "OK").doClick());
                waitFor(() -> MappingEdits.target(place, data) != null);
                SwingUtilities.invokeAndWait(
                    () -> {
                      var created = MappingEdits.target(place, data);
                      check(
                          created instanceof Node
                              && "plant".equals(created.get("natural"))
                              && !created.hasKey("landuse")
                              && "2026-11-08".equals(created.get("survey:date")),
                          "Corrected plant creates point");
                      check(
                          data.getWays().stream()
                              .anyMatch(
                                  w ->
                                      "Regional Park".equals(w.get("name"))
                                          && "old-photo".equals(w.get("fotoshi"))),
                          "Park unchanged");
                      UndoRedoHandler.getInstance().undo();
                      check(MappingEdits.target(place, data) == null, "Plant creation undoable");
                      panel.close();
                    });
                System.out.println(
                    "TAG_REVIEW_GUI_PASS: editable opt-out rows, reviewed values, no forced"
                        + " references, add/Undo/Redo marker lifecycle, cancel without edits;"
                        + " synthetic fixture, no uploads");
                System.exit(0);
              } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
              }
            },
            "tag-review-proof")
        .start();
    MainApplication.main(args);
  }

  private static JDialog dialog() {
    for (Window window : Window.getWindows())
      if (window instanceof JDialog d && d.isShowing() && d.getTitle().equals("Add to map"))
        return d;
    return null;
  }

  private static <T> T find(Container parent, Class<T> type) {
    for (Component c : parent.getComponents()) {
      if (type.isInstance(c)) return type.cast(c);
      if (c instanceof Container child) {
        T match = find(child, type);
        if (match != null) return match;
      }
    }
    return null;
  }

  private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
    for (int i = 0; i < 120; i++) {
      boolean[] ready = {false};
      SwingUtilities.invokeAndWait(() -> ready[0] = condition.getAsBoolean());
      if (ready[0]) return;
      Thread.sleep(100);
    }
    throw new AssertionError("Timed out");
  }

  private static void capture(String name) throws Exception {
    Thread.sleep(250);
    ImageIO.write(
        new Robot().createScreenCapture(new Rectangle(0, 0, 1440, 900)),
        "png",
        output.resolve(name).toFile());
  }

  private static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }
}
