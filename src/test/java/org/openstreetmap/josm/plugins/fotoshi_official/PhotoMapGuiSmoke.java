// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.gui.MainApplication;

/** Live public gallery/camera positions plus the reported OCR fixture; never calls OCR. */
public final class PhotoMapGuiSmoke {
  private static final String BARBER = "YIEhjWXkXkBV6iZZox", PHOTO = "HO2jXBJN8HeHSyA1ujlHag0m";
  private static final String OCR =
      "ÖFFNUNGSZEITEN\n"
          + "Dienstag bis Freitag\n"
          + "09:00 - 12:00\n"
          + "13:00 - 19:00\n"
          + "Samstag\n"
          + "08:00 - 17:00\n"
          + "Montag Geschlossen";
  private static Path output;

  private PhotoMapGuiSmoke() {}

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 160 && MainApplication.getMap() == null; i++) Thread.sleep(250);
                output =
                    Path.of(System.getProperty("fotoshi.screenshots", ".cache/photo-map-proof"));
                Files.createDirectories(output);
                SwingUtilities.invokeAndWait(
                    () -> {
                      MainApplication.getMainFrame().setBounds(10, 10, 1420, 880);
                      MainApplication.getMap()
                          .mapView
                          .zoomTo(new Bounds(46.9951, 8.6058, 46.9960, 8.6073));
                      GuiSmoke.activate();
                    });
                waitFor(
                    () -> GuiSmoke.layer().places().stream().anyMatch(p -> p.fid().equals(BARBER)));
                SwingUtilities.invokeAndWait(
                    () -> {
                      Place place =
                          GuiSmoke.layer().places().stream()
                              .filter(p -> p.fid().equals(BARBER))
                              .findFirst()
                              .orElseThrow();
                      GuiSmoke.layer().select(place);
                    });
                waitFor(() -> GuiSmoke.viewer().canvas.hasImage());
                SwingUtilities.invokeAndWait(
                    () -> {
                      GuiSmoke.viewer().photo(place(), PHOTO);
                      window().setBounds(850, 60, 560, 730);
                    });
                waitFor(
                    () ->
                        PHOTO.equals(GuiSmoke.viewer().displayedPhotoId())
                            && GuiSmoke.viewer().canvas.hasImage());
                Thread.sleep(300);
                PhotoPositions positions =
                    (PhotoPositions) field(GuiSmoke.layer(), "cameraPositions");
                AtomicReference<PhotoPositions.Pin> selected = new AtomicReference<>(),
                    other = new AtomicReference<>();
                SwingUtilities.invokeAndWait(
                    () -> {
                      var pins = positions.pins(GuiSmoke.layer().places());
                      selected.set(
                          pins.stream()
                              .filter(p -> p.photo().id().equals(PHOTO))
                              .findFirst()
                              .orElseThrow());
                      other.set(
                          pins.stream()
                              .filter(p -> p.photo().id().equals("HHjotNQsM3fEGjWgxVmpKGoJ"))
                              .findFirst()
                              .orElseThrow());
                      assertButtons(window().getContentPane());
                      check(
                          pins.stream().filter(p -> p.place().fid().equals(BARBER)).count() == 2,
                          "Both gallery camera positions");
                    });
                assertPixel(selected.get(), PhotoPositions.SELECTED);
                capture("01-photo-positions-viewer.png");
                // Real map click: exact photo identity, not a nearest-place substitution.
                Point[] click = {null};
                SwingUtilities.invokeAndWait(
                    () -> {
                      click[0] =
                          MainApplication.getMap()
                              .mapView
                              .getPoint(selected.get().photo().location());
                      Point origin = MainApplication.getMap().mapView.getLocationOnScreen();
                      click[0].translate(origin.x, origin.y);
                    });
                Robot robot = new Robot();
                robot.mouseMove(click[0].x, click[0].y);
                robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
                robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
                waitFor(
                    () ->
                        selected.get().photo().id().equals(GuiSmoke.viewer().displayedPhotoId())
                            && GuiSmoke.viewer().canvas.hasImage());
                SwingUtilities.invokeAndWait(
                    () ->
                        check(
                            selected
                                .get()
                                .place()
                                .fid()
                                .equals(GuiSmoke.viewer().selectedPlaceId()),
                            "Exact clicked photo's FID"));
                assertPixel(selected.get(), PhotoPositions.SELECTED);
                SwingUtilities.invokeAndWait(() -> window().setBounds(500, 60, 900, 730));
                Thread.sleep(250);
                SwingUtilities.invokeAndWait(() -> assertButtons(window().getContentPane()));
                capture("02-wide-viewer-actions.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      window().setBounds(850, 60, 510, 730);
                      ((JButton) field(GuiSmoke.viewer(), "reload")).setVisible(true);
                    });
                Thread.sleep(250);
                SwingUtilities.invokeAndWait(() -> assertButtons(window().getContentPane()));
                capture("03-narrow-viewer-reload.png");
                SwingUtilities.invokeAndWait(
                    () -> ((JButton) field(GuiSmoke.viewer(), "reload")).setVisible(false));
                SwingUtilities.invokeAndWait(
                    () -> {
                      GuiSmoke.viewer().photo(selected.get().place(), PHOTO);
                      window().setBounds(850, 60, 560, 730);
                    });
                waitFor(
                    () ->
                        PHOTO.equals(GuiSmoke.viewer().displayedPhotoId())
                            && GuiSmoke.viewer().canvas.hasImage());
                SwingUtilities.invokeLater(
                    () -> GuiSmoke.viewer().showTextResult(new TextExtraction.Result(OCR, false)));
                waitFor(() -> field(GuiSmoke.viewer(), "textResult") != null);
                SwingUtilities.invokeAndWait(() -> panel().format.doClick());
                waitFor(() -> panel().undo.isEnabled());
                SwingUtilities.invokeAndWait(
                    () ->
                        check(
                            panel()
                                .text
                                .getText()
                                .equals("Tu-Fr 09:00-12:00,13:00-19:00; Sa 08:00-17:00; Mo off"),
                            "Exact reported OCR result, closure retained"));
                capture("04-barber-hours-formatted.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      panel().undo.doClick();
                      check(panel().text.getText().equals(OCR), "Exact real OCR Undo");
                      ((JDialog) field(GuiSmoke.viewer(), "textDialog")).dispose();
                      GuiSmoke.viewer().destroy();
                    });
                System.out.println(
                    "PHOTO_MAP_GUI_PASS: live camera coordinates, pale/green pixels, exact"
                        + " map-photo click, adaptive controls at 510/560/900 widths, real OCR"
                        + " fixture/Undo; no OCR call");
                System.exit(0);
              } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
              }
            },
            "fotoshi-photo-map-proof")
        .start();
    MainApplication.main(args);
  }

  private static Place place() {
    return (Place) field(GuiSmoke.viewer(), "selectedPlace");
  }

  private static JDialog window() {
    return (JDialog) field(GuiSmoke.viewer(), "dialog");
  }

  private static OcrTextPanel panel() {
    return (OcrTextPanel) field(GuiSmoke.viewer(), "textResult");
  }

  private static Object field(Object object, String name) {
    try {
      Field field = object.getClass().getDeclaredField(name);
      field.setAccessible(true);
      return field.get(object);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private static void assertPixel(PhotoPositions.Pin pin, Color expected) throws Exception {
    Point[] point = {null};
    SwingUtilities.invokeAndWait(
        () -> {
          point[0] = MainApplication.getMap().mapView.getPoint(pin.photo().location());
          Point origin = MainApplication.getMap().mapView.getLocationOnScreen();
          point[0].translate(origin.x, origin.y);
        });
    Color actual = new Robot().getPixelColor(point[0].x, point[0].y);
    check(
        actual.getRGB() == expected.getRGB(),
        "Camera pixel " + pin.photo().id() + ": " + actual + " expected " + expected);
  }

  private static void assertButtons(Container root) {
    for (Component child : root.getComponents()) {
      if (child instanceof AbstractButton button && button.isShowing()) {
        check(
            button.getWidth() >= button.getPreferredSize().width,
            "Label fits: " + button.getText());
        Rectangle inWindow =
            SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), window());
        check(
            new Rectangle(0, 0, window().getWidth(), window().getHeight()).contains(inWindow),
            "Button stays in viewer");
      }
      if (child instanceof Container container) assertButtons(container);
    }
  }

  private static void waitFor(java.util.function.BooleanSupplier predicate) throws Exception {
    for (int i = 0; i < 160; i++) {
      boolean[] ok = {false};
      SwingUtilities.invokeAndWait(() -> ok[0] = predicate.getAsBoolean());
      if (ok[0]) return;
      Thread.sleep(200);
    }
    SwingUtilities.invokeAndWait(
        () ->
            System.err.println(
                "Photo-map timeout: place="
                    + GuiSmoke.viewer().selectedPlaceId()
                    + ", photo="
                    + GuiSmoke.viewer().displayedPhotoId()
                    + ", notice="
                    + ((JLabel) field(GuiSmoke.viewer(), "notice")).getText()));
    capture("failure-state.png");
    throw new AssertionError("Timed out waiting for photo-map GUI state");
  }

  private static void capture(String name) throws Exception {
    Thread.sleep(150);
    Rectangle screen =
        GraphicsEnvironment.getLocalGraphicsEnvironment()
            .getDefaultScreenDevice()
            .getDefaultConfiguration()
            .getBounds();
    BufferedImage image = new Robot().createScreenCapture(screen);
    ImageIO.write(image, "png", output.resolve(name).toFile());
  }

  private static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }
}
