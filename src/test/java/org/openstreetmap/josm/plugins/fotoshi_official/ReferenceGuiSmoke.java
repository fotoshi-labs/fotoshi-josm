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

/** Native modal choices on an isolated synthetic dataset; no network/OSM uploads. */
public final class ReferenceGuiSmoke {
  private ReferenceGuiSmoke() {}

  private static MappingPanel panel;
  private static Node node;
  private static JFrame host;
  private static Path output;

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(250);
                output =
                    Path.of(System.getProperty("fotoshi.screenshots", ".cache/reference-proof"));
                Files.createDirectories(output);
                SwingUtilities.invokeAndWait(
                    () -> {
                      DataSet data = new DataSet();
                      node = new Node(12345, 1);
                      node.setCoor(new LatLon(47, 8));
                      data.addPrimitive(node);
                      MainApplication.getLayerManager()
                          .addLayer(
                              new org.openstreetmap.josm.gui.layer.OsmDataLayer(
                                  data, "Reference dialog test fixture", null));
                      Photo photo = PhotoPositionsTest.photo("photo123", new LatLon(47, 8), 0.0);
                      Place place =
                          new Place(
                              "place123",
                              node.getCoor(),
                              "n12345",
                              "",
                              "Test fixture",
                              "Cafe",
                              1,
                              Place.Source.OSM,
                              List.of(photo),
                              Map.of("amenity", "cafe"));
                      panel = new MappingPanel(() -> place, () -> photo);
                      host = new JFrame("Reference-tag controls — synthetic fixture");
                      host.add(panel);
                      host.setBounds(200, 200, 720, 180);
                      host.setVisible(true);
                    });
                setTag(null);
                click();
                waitFor(() -> "photo123".equals(node.get("fotoshi")));
                SwingUtilities.invokeAndWait(
                    () -> {
                      panel.refresh();
                      check(!button().isEnabled(), "Current photo ID greys out action");
                      UndoRedoHandler.getInstance().undo();
                    });
                check(node.get("fotoshi") == null, "Undo restores missing tag");
                setTag("alpha;beta");
                int before = UndoRedoHandler.getInstance().getUndoCommands().size();
                click();
                waitFor(() -> dialog("Existing reference tag") != null);
                capture("01-reference-conflict.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      JDialog warning = dialog("Existing reference tag");
                      check(
                          GuiSmoke.findButton(warning, "Overwrite") == null
                              && GuiSmoke.findButton(warning, "Add to list") == null,
                          "Photo conflicts offer no write action");
                    });
                choose("Existing reference tag", "Copy");
                String copied =
                    (String)
                        Toolkit.getDefaultToolkit()
                            .getSystemClipboard()
                            .getData(java.awt.datatransfer.DataFlavor.stringFlavor);
                check(copied.equals("photo123"), "Copy returns only requested photo ID");
                choose("Existing reference tag", "Close");
                settle();
                check(
                    node.get("fotoshi").equals("alpha;beta")
                        && UndoRedoHandler.getInstance().getUndoCommands().size() == before,
                    "Copy/Close creates no edit or Undo command");
                setTag("one;two;three;four;five;six");
                click();
                choose("Existing reference tag", "Close");
                check(
                    node.get("fotoshi").equals("one;two;three;four;five;six"),
                    "Long existing lists are unchanged");
                // Place references use their actual established key and the same explicit choices.
                SwingUtilities.invokeAndWait(
                    () -> {
                      node.put("ref:fotoshi", "older-place");
                      panel.refresh();
                    });
                SwingUtilities.invokeLater(
                    () -> GuiSmoke.findButton(panel, "+ ref:fotoshi=*").doClick());
                choose("Existing reference tag", "Add to list");
                waitFor(() -> "older-place;place123".equals(node.get("ref:fotoshi")));
                SwingUtilities.invokeAndWait(
                    () -> {
                      panel.refresh();
                      check(
                          !GuiSmoke.findButton(panel, "+ ref:fotoshi=*").isEnabled(),
                          "Current place ID greys out action");
                    });
                SwingUtilities.invokeAndWait(
                    () -> {
                      var survey = GuiSmoke.findButton(panel, "+ survey:date=*");
                      check(survey.isEnabled(), "Missing survey date enabled");
                      survey.doClick();
                      check(
                          "2026-11-08".equals(node.get("survey:date")),
                          "Selected photo date applied");
                      check(!survey.isEnabled(), "Equal date disables action");
                      UndoRedoHandler.getInstance().undo();
                      check(!node.hasKey("survey:date"), "Survey date undo restores missing tag");
                      node.put("survey:date", "2026-11-09");
                      panel.refresh();
                      check(!survey.isEnabled(), "Newer date disables action");
                      node.put("survey:date", "2025-11-08");
                      panel.refresh();
                      check(survey.isEnabled(), "Older date enables action");
                    });
                capture("02-survey-date-buttons.png");
                SwingUtilities.invokeLater(
                    () -> GuiSmoke.findButton(panel, "+ survey:date=*").doClick());
                waitFor(() -> dialog("Replace OSM tag") != null);
                capture("03-survey-date-confirmation.png");
                choose("Replace OSM tag", "Cancel");
                check("2025-11-08".equals(node.get("survey:date")), "Cancel preserves older date");
                SwingUtilities.invokeLater(
                    () -> GuiSmoke.findButton(panel, "+ survey:date=*").doClick());
                choose("Replace OSM tag", "OK");
                waitFor(() -> "2026-11-08".equals(node.get("survey:date")));
                SwingUtilities.invokeAndWait(
                    () -> {
                      UndoRedoHandler.getInstance().undo();
                      check(
                          "2025-11-08".equals(node.get("survey:date")), "Undo restores older date");
                      panel.close();
                      host.dispose();
                    });
                System.out.println(
                    "REFERENCE_GUI_PASS: literal tag buttons, disabled existing IDs,"
                        + " copy-only photo conflicts, unchanged"
                        + " cancellation and native Undo; synthetic data only");
                System.exit(0);
              } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
              }
            },
            "reference-gui-proof")
        .start();
    MainApplication.main(args);
  }

  private static JButton button() {
    return GuiSmoke.findButton(panel, "+ fotoshi=*");
  }

  private static void setTag(String value) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          node.put("fotoshi", value);
          panel.refresh();
        });
  }

  private static void click() {
    SwingUtilities.invokeLater(
        () -> {
          panel.refresh();
          button().doClick();
        });
  }

  private static JDialog dialog(String title) {
    for (Window window : Window.getWindows())
      if (window instanceof JDialog d && d.isVisible() && d.getTitle().equals(title)) return d;
    return null;
  }

  private static void choose(String title, String label) throws Exception {
    waitFor(() -> dialog(title) != null);
    SwingUtilities.invokeAndWait(
        () -> {
          JButton choice = GuiSmoke.findButton(dialog(title), label);
          check(choice != null, "Choice exists: " + label);
          choice.doClick();
        });
  }

  private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
    for (int i = 0; i < 160; i++) {
      boolean[] okay = {false};
      SwingUtilities.invokeAndWait(() -> okay[0] = condition.getAsBoolean());
      if (okay[0]) return;
      Thread.sleep(50);
    }
    throw new AssertionError("Timed out waiting for reference dialog state");
  }

  private static void settle() throws Exception {
    Thread.sleep(100);
    SwingUtilities.invokeAndWait(() -> {});
  }

  private static void capture(String file) throws Exception {
    settle();
    ImageIO.write(
        new Robot().createScreenCapture(new Rectangle(0, 0, 1440, 900)),
        "png",
        output.resolve(file).toFile());
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
