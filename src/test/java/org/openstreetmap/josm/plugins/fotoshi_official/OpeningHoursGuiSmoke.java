// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.*;
import java.nio.file.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.gui.MainApplication;

/** Real Fotoshi result dialog with deterministic OCR text; no paid recognition/network requests. */
public final class OpeningHoursGuiSmoke {
  private OpeningHoursGuiSmoke() {}

  private static PhotoViewer viewer;
  private static Path output;
  private static final String FIXTURE =
      "Café Fotoshi\nMonday-Friday 9am-5pm\nExcept holidays — verify manually";

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(250);
                SwingUtilities.invokeAndWait(
                    () -> {
                      MainApplication.getMainFrame().setBounds(10, 10, 1000, 700);
                      viewer = new PhotoViewer();
                      viewer.show();
                    });
                output =
                    Path.of(System.getProperty("fotoshi.screenshots", ".cache/opening-hours-gui"));
                Files.createDirectories(output);
                openResult();
                focusTextWithMouse();
                SwingUtilities.invokeAndWait(
                    () -> {
                      OcrTextPanel panel = panel();
                      check(
                          panel.format.isEnabled() && !panel.undo.isEnabled(),
                          "Available without selection");
                      int start = FIXTURE.indexOf("Monday");
                      panel.text.select(start, start + "Monday-Friday 9am-5pm".length());
                    });
                capture("01-selected-hours.png");
                // Click the real native control with Robot, then copy using the keyboard.
                Robot robot = new Robot();
                Point[] location = new Point[1];
                SwingUtilities.invokeAndWait(
                    () -> {
                      JButton button = panel().format;
                      location[0] = button.getLocationOnScreen();
                      location[0].translate(button.getWidth() / 2, button.getHeight() / 2);
                    });
                robot.mouseMove(location[0].x, location[0].y);
                robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
                robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
                waitFor(() -> panel().undo.isEnabled() && panel().text.isFocusOwner());
                robot.keyPress(KeyEvent.VK_CONTROL);
                robot.keyPress(KeyEvent.VK_C);
                robot.keyRelease(KeyEvent.VK_C);
                robot.keyRelease(KeyEvent.VK_CONTROL);
                robot.waitForIdle();
                String copied =
                    (String)
                        Toolkit.getDefaultToolkit()
                            .getSystemClipboard()
                            .getData(DataFlavor.stringFlavor);
                check(
                    copied.equals("Mo-Fr 09:00-17:00"),
                    "Native copy of retained formatted selection");
                capture("02-formatted-hours.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      OcrTextPanel panel = panel();
                      check(
                          panel
                              .text
                              .getText()
                              .equals(
                                  FIXTURE.replace("Monday-Friday 9am-5pm", "Mo-Fr 09:00-17:00")),
                          "Surrounding exception retained");
                      panel.undo.doClick();
                      check(panel.text.getText().equals(FIXTURE), "Exact undo");
                      panel.text.setCaretPosition(0);
                      panel.format.doClick();
                    });
                waitFor(() -> panel().status.getText().startsWith("Cannot safely"));
                SwingUtilities.invokeAndWait(
                    () ->
                        check(
                            panel().text.getText().equals(FIXTURE),
                            "Exception rejection without editing"));
                capture("03-unsupported-exception.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      try {
                        var cancel = PhotoViewer.class.getDeclaredMethod("cancelText");
                        cancel.setAccessible(true);
                        cancel.invoke(viewer);
                      } catch (ReflectiveOperationException error) {
                        throw new AssertionError(error);
                      }
                      check(panelOrNull() == null, "OCR retry invalidated old result/history");
                    });
                openResult();
                SwingUtilities.invokeAndWait(
                    () -> {
                      check(
                          !panel().undo.isEnabled() && panel().text.getCaretPosition() == 0,
                          "New OCR history clean");
                      panel().reset("Monday-Friday 9am-5pm", false);
                      panel().text.setCaretPosition(4);
                      panel().format.doClick();
                    });
                waitFor(() -> panel().undo.isEnabled());
                capture("04-whole-text-formatted.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      check(
                          panel().text.getText().equals("Mo-Fr 09:00-17:00")
                              && panel().text.getSelectedText().equals("Mo-Fr 09:00-17:00"),
                          "Whole text formatted without a selection");
                      panel().undo.doClick();
                      check(
                          panel().text.getText().equals("Monday-Friday 9am-5pm")
                              && panel().text.getCaretPosition() == 4
                              && panel().text.getSelectionStart() == panel().text.getSelectionEnd(),
                          "Whole text Undo restores caret");
                      try {
                        var selected = PhotoViewer.class.getDeclaredField("selectedPlace");
                        selected.setAccessible(true);
                        selected.set(
                            viewer,
                            new Place(
                                "localFixture",
                                new LatLon(47, 8),
                                "",
                                "",
                                "Fixture",
                                "",
                                1,
                                Place.Source.FOTOSHI,
                                List.of(),
                                java.util.Map.of()));
                        var display = PhotoViewer.class.getDeclaredMethod("display", Photo.class);
                        display.setAccessible(true);
                        // Empty URL fails locally; this test must not fetch images or call OCR.
                        display.invoke(
                            viewer,
                            new Photo(
                                "fixture2",
                                "tester",
                                "2026-11-12",
                                "day",
                                "CC BY",
                                "",
                                "",
                                "",
                                null));
                      } catch (ReflectiveOperationException error) {
                        throw new AssertionError(error);
                      }
                      check(panelOrNull() == null, "Photo change closed/reset old OCR dialog");
                      viewer.destroy();
                    });
                System.out.println(
                    "OPENING_HOURS_GUI_PASS: native selection/click/copy, whole-text formatting,"
                        + " undo, unchanged failure, OCR retry/photo reset and dialog layout;"
                        + " fixture OCR only");
                System.exit(0);
              } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
              }
            },
            "opening-hours-gui-proof")
        .start();
    MainApplication.main(args);
  }

  private static void focusTextWithMouse() throws Exception {
    Point[] target = new Point[1];
    SwingUtilities.invokeAndWait(
        () -> {
          Window window = SwingUtilities.getWindowAncestor(panel());
          window.toFront();
          target[0] = panel().text.getLocationOnScreen();
          target[0].translate(8, 8);
        });
    Robot robot = new Robot();
    robot.mouseMove(target[0].x, target[0].y);
    robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
    robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
    robot.waitForIdle();
    // A bare CI X server has no window manager to activate new dialogs.
    // Retrying a focus request here only establishes the precondition before
    // selecting text; formatting/copy must still pass using real input.
    waitFor(
        () -> {
          Window window = SwingUtilities.getWindowAncestor(panel());
          window.requestFocus();
          panel().text.requestFocusInWindow();
          return panel().text.isFocusOwner();
        });
  }

  private static void openResult() throws Exception {
    SwingUtilities.invokeLater(
        () -> viewer.showTextResult(new TextExtraction.Result(FIXTURE, false)));
    waitFor(() -> panelOrNull() != null && SwingUtilities.getWindowAncestor(panel()).isVisible());
    SwingUtilities.invokeAndWait(() -> panel().text.requestFocusInWindow());
    SwingUtilities.invokeAndWait(
        () -> {
          Rectangle available =
              GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
          Window window = SwingUtilities.getWindowAncestor(panel());
          check(available.contains(window.getBounds()), "Result dialog fits desktop");
          for (JButton button : new JButton[] {panel().format, panel().undo}) {
            Rectangle bounds =
                SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), window);
            check(
                new Rectangle(0, 0, window.getWidth(), window.getHeight()).contains(bounds),
                "Formatting control not clipped");
          }
        });
  }

  private static OcrTextPanel panelOrNull() {
    try {
      var field = PhotoViewer.class.getDeclaredField("textResult");
      field.setAccessible(true);
      return (OcrTextPanel) field.get(viewer);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private static OcrTextPanel panel() {
    return java.util.Objects.requireNonNull(panelOrNull());
  }

  private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
    for (int i = 0; i < 300; i++) {
      boolean[] done = {false};
      SwingUtilities.invokeAndWait(() -> done[0] = condition.getAsBoolean());
      if (done[0]) return;
      Thread.sleep(30);
    }
    throw new AssertionError("Timed out waiting for OCR dialog state");
  }

  private static void capture(String name) throws Exception {
    Thread.sleep(150);
    Rectangle screen =
        GraphicsEnvironment.getLocalGraphicsEnvironment()
            .getDefaultScreenDevice()
            .getDefaultConfiguration()
            .getBounds();
    ImageIO.write(new Robot().createScreenCapture(screen), "png", output.resolve(name).toFile());
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
