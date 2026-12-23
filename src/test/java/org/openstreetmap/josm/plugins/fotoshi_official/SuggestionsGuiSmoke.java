// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.data.UndoRedoHandler;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.gui.MainApplication;

/** Public Barber Zone photos; all suggestion text and target OSM objects are labelled fixtures. */
public final class SuggestionsGuiSmoke {
  private static PhotoViewer viewer;
  private static Place base, fixture;
  private static Node node;
  private static Path output;

  private SuggestionsGuiSmoke() {}

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(250);
                output =
                    Path.of(System.getProperty("fotoshi.screenshots", ".cache/suggestions-proof"));
                Files.createDirectories(output);
                SwingUtilities.invokeAndWait(
                    () -> {
                      MainApplication.getMainFrame().setBounds(10, 10, 1420, 880);
                      GuiSmoke.activate();
                      MainApplication.getMap()
                          .mapView
                          .zoomTo(
                              new org.openstreetmap.josm.data.Bounds(
                                  46.9951, 8.6053, 46.9963, 8.6083));
                    });
                waitFor(
                    () ->
                        GuiSmoke.layer().places().stream()
                            .anyMatch(p -> p.fid().equals("YIEhjWXkXkBV6iZZox")));
                SwingUtilities.invokeAndWait(
                    () -> {
                      viewer = GuiSmoke.viewer();
                      GuiSmoke.layer()
                          .select(
                              GuiSmoke.layer().places().stream()
                                  .filter(p -> p.fid().equals("YIEhjWXkXkBV6iZZox"))
                                  .findFirst()
                                  .orElseThrow());
                    });
                waitFor(() -> viewer.canvas.hasImage());
                SwingUtilities.invokeAndWait(
                    () -> {
                      base = (Place) field(viewer, "selectedPlace");
                      var evidence =
                          List.of(
                              new FotoshiSuggestions.Evidence(
                                  base.photos().getFirst().id(),
                                  "BARBER ZONE — synthetic name proposal for UI review"));
                      var suggestions =
                          new FotoshiSuggestions(
                              List.of(
                                  new FotoshiSuggestions.Item(
                                      "name", "BARBER ZONE", "fpi_osm_attributes_v3", evidence),
                                  new FotoshiSuggestions.Item(
                                      "opening_hours",
                                      "Dienstag bis Freitag 09:00 - 12:00, 13:00 - 19:00",
                                      "fpi_osm_attributes_v2",
                                      List.of(
                                          new FotoshiSuggestions.Evidence(
                                              base.photos().getFirst().id(),
                                              "Synthetic hours example; review the photo before"
                                                  + " use"))),
                                  new FotoshiSuggestions.Item(
                                      "addr:full",
                                      "Bahnhofstrasse 26, 6440 Brunnen",
                                      "fpi_osm_attributes_v2",
                                      List.of(
                                          new FotoshiSuggestions.Evidence(
                                              base.photos().getFirst().id(),
                                              "Synthetic address reference"))),
                                  new FotoshiSuggestions.Item(
                                      "payment:cards",
                                      "yes",
                                      "fpi_osm_attributes_v2",
                                      List.of(
                                          new FotoshiSuggestions.Evidence(
                                              base.photos().getFirst().id(),
                                              "Synthetic payment example")))),
                              "preview_fixture",
                              "inferred_ocr");
                      var data = MainApplication.getLayerManager().getEditDataSet();
                      node = new Node(7654321, 1);
                      node.setCoor(base.location());
                      node.put("name", "Existing OSM name");
                      node.put("shop", "hairdresser");
                      data.addPrimitive(node);
                      fixture =
                          new Place(
                              base.fid(),
                              base.location(),
                              "n7654321",
                              base.overtureId(),
                              base.name(),
                              base.category(),
                              base.photoCount(),
                              Place.Source.OSM,
                              base.photos(),
                              base.tags(),
                              base.overture(),
                              base.definingTags(),
                              suggestions);
                      set(viewer, "selectedPlace", fixture);
                      ((MappingPanel) field(viewer, "mapping")).refresh();
                      ((JDialog) field(viewer, "dialog")).setBounds(850, 35, 560, 820);
                    });
                capture("01-existing-osm-source-buttons.png");
                if ("1".equals(System.getenv("FOTOSHI_PREVIEW_INTERACTIVE"))) {
                  SwingUtilities.invokeAndWait(
                      () -> {
                        JFrame modes = new JFrame("Suggestion preview fixtures — uploads disabled");
                        JPanel choices = new JPanel(new FlowLayout());
                        JButton existing = new JButton("Existing OSM fixture"),
                            fresh = new JButton("New Fotoshi place fixture");
                        existing.addActionListener(
                            e -> {
                              set(viewer, "selectedPlace", fixture);
                              ((MappingPanel) field(viewer, "mapping")).refresh();
                            });
                        fresh.addActionListener(
                            e -> {
                              set(
                                  viewer,
                                  "selectedPlace",
                                  new Place(
                                      "new-fotoshi-fixture",
                                      base.location(),
                                      "",
                                      "",
                                      "Fotoshi-created place",
                                      base.category(),
                                      base.photoCount(),
                                      Place.Source.FOTOSHI,
                                      base.photos(),
                                      Map.of("shop", "hairdresser"),
                                      OvertureData.empty(),
                                      Map.of("shop", "hairdresser"),
                                      fixture.suggestions()));
                              ((MappingPanel) field(viewer, "mapping")).refresh();
                            });
                        choices.add(existing);
                        choices.add(fresh);
                        modes.add(choices);
                        modes.pack();
                        modes.setLocation(30, 100);
                        modes.setVisible(true);
                        new javax.swing.Timer(
                                200, event -> ((JButton) field(viewer, "ocr")).setEnabled(false))
                            .start();
                      });
                  System.out.println(
                      "Interactive suggestion fixture preview; isolated profile, OSM API offline,"
                          + " no paid OCR or upload.");
                  return;
                }

                SwingUtilities.invokeAndWait(
                    () ->
                        GuiSmoke.findButton(
                                (MappingPanel) field(viewer, "mapping"), "Fotoshi suggestions")
                            .doClick());
                waitFor(() -> dialog("Fotoshi suggestions") != null);
                capture("02-existing-suggestions.png");
                SwingUtilities.invokeLater(
                    () -> GuiSmoke.findButton(dialog("Fotoshi suggestions"), "Replace…").doClick());
                waitFor(() -> dialog("Replace OSM tag") != null);
                capture("03-replace-name-confirmation.png");
                SwingUtilities.invokeAndWait(
                    () -> GuiSmoke.findButton(dialog("Replace OSM tag"), "OK").doClick());
                waitFor(() -> "BARBER ZONE".equals(node.get("name")));
                capture("04-name-added.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      check(
                          !GuiSmoke.findButton(dialog("Fotoshi suggestions"), "Added").isEnabled(),
                          "Added name disabled");
                      UndoRedoHandler.getInstance().undo();
                      check(
                          node.get("name").equals("Existing OSM name"),
                          "Exact name restored by native Undo");
                      GuiSmoke.findButton(dialog("Fotoshi suggestions"), "Format Opening Hours")
                          .doClick();
                    });
                waitFor(() -> dialog("Format Opening Hours") != null);
                SwingUtilities.invokeAndWait(
                    () ->
                        GuiSmoke.findButton(dialog("Format Opening Hours"), "Format Opening Hours")
                            .doClick());
                waitFor(
                    () ->
                        find(dialog("Format Opening Hours"), OcrTextPanel.class)
                            .text
                            .getText()
                            .contains("Tu-Fr"));
                capture("05-hours-format-and-copy.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      check(!node.hasKey("opening_hours"), "Formatting never writes an OSM tag");
                      dialog("Format Opening Hours").dispose();
                      JDialog suggestions = dialog("Fotoshi suggestions");
                      JScrollPane scroll = find(suggestions, JScrollPane.class);
                      scroll
                          .getVerticalScrollBar()
                          .setValue(scroll.getVerticalScrollBar().getMaximum());
                    });
                capture("06-address-copy-only.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      dialog("Fotoshi suggestions").dispose();
                      Place ugp =
                          new Place(
                              "new-fotoshi-fixture",
                              base.location(),
                              "",
                              "",
                              "Fotoshi-created place (fixture)",
                              base.category(),
                              base.photoCount(),
                              Place.Source.FOTOSHI,
                              base.photos(),
                              Map.of("shop", "hairdresser"),
                              OvertureData.empty(),
                              Map.of("shop", "hairdresser"),
                              fixture.suggestions());
                      set(viewer, "selectedPlace", ugp);
                      ((MappingPanel) field(viewer, "mapping")).refresh();
                    });
                SwingUtilities.invokeLater(
                    () ->
                        GuiSmoke.findButton(
                                (MappingPanel) field(viewer, "mapping"), "+ Add place to OSM…")
                            .doClick());
                waitFor(() -> dialog("Add to map") != null);
                SwingUtilities.invokeAndWait(
                    () -> {
                      TagReviewTable table = find(dialog("Add to map"), TagReviewTable.class);
                      boolean found = false;
                      for (int row = 0; row < table.getRowCount(); row++)
                        if (table.getValueAt(row, 1).equals("name")) {
                          found = true;
                          check(
                              Boolean.FALSE.equals(table.getValueAt(row, 0)),
                              "New name suggestion unchecked");
                        }
                      check(found, "New Fotoshi place exposes name for explicit acceptance");
                    });
                capture("07-new-fotoshi-place-review.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      GuiSmoke.findButton(dialog("Add to map"), "Cancel").doClick();
                      viewer.destroy();
                    });
                System.out.println(
                    "SUGGESTIONS_GUI_PASS: source buttons, explicit name replace/Added/Undo, hours"
                        + " formatter without edits, address copy-only, unchecked new-place"
                        + " suggestions; labelled fixtures, no uploads");
                System.exit(0);
              } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
              }
            },
            "suggestions-proof")
        .start();
    MainApplication.main(args);
  }

  private static Object field(Object target, String name) {
    try {
      Field field = target.getClass().getDeclaredField(name);
      field.setAccessible(true);
      return field.get(target);
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private static void set(Object target, String name, Object value) {
    try {
      Field field = target.getClass().getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
      if (name.equals("selectedPlace") && value instanceof Place p) {
        var source = PhotoViewer.class.getDeclaredMethod("sourceDetails", Place.class);
        source.setAccessible(true);
        source.invoke(target, p);
        ((JLabel) field(target, "title")).setText(p.name());
        ((PresetLabel) field(target, "category")).place(p);
      }
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private static JDialog dialog(String title) {
    for (Window w : Window.getWindows())
      if (w instanceof JDialog d && d.isShowing() && d.getTitle().equals(title)) return d;
    return null;
  }

  private static <T> T find(Container root, Class<T> type) {
    for (Component c : root.getComponents()) {
      if (type.isInstance(c)) return type.cast(c);
      if (c instanceof Container child) {
        T match = find(child, type);
        if (match != null) return match;
      }
    }
    return null;
  }

  private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
    for (int i = 0; i < 160; i++) {
      boolean[] done = {false};
      SwingUtilities.invokeAndWait(() -> done[0] = condition.getAsBoolean());
      if (done[0]) return;
      Thread.sleep(200);
    }
    throw new AssertionError("Timed out");
  }

  private static void capture(String file) throws Exception {
    Thread.sleep(350);
    ImageIO.write(
        new Robot().createScreenCapture(new Rectangle(0, 0, 1440, 900)),
        "png",
        output.resolve(file).toFile());
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
