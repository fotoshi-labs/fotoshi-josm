// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.Json;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;
import javax.swing.*;
import org.openstreetmap.josm.data.coor.LatLon;

public final class PhotoPositionsTest {
  private PhotoPositionsTest() {}

  public static void main(String[] args) throws Exception {
    Photo preview = photo("preview", new LatLon(47, 8), 0.0);
    Photo selected = photo("selected", new LatLon(47.001, 8.001), 90.0);
    Photo missing = photo("missing", null, null);
    Place place = place("place", List.of(preview));
    PhotoPositions positions = new PhotoPositions();
    check(positions.pins(List.of(place)).isEmpty(), "No photo positions before selecting a place");
    positions.update(
        new PhotoPositions.Gallery(place, List.of(preview, selected, missing), selected.id()));
    var pins =
        positions.pins(
            List.of(
                place,
                place("unrelated", List.of(photo("unrelated-photo", new LatLon(47, 8), 0.0)))));
    check(
        pins.size() == 2 && pins.getLast().photo().id().equals(selected.id()),
        "Deduplicate, no invented coordinates, selected paints last");
    positions.update(new PhotoPositions.Gallery(place, List.of(selected), selected.id()));
    check(positions.pins(List.of(place)).size() == 1, "Page replaces stale preview metadata");
    check(
        positions.pins(List.of()).getFirst().photo().equals(selected),
        "Selected gallery remains available after panning");
    positions.update(new PhotoPositions.Gallery(null, List.of(), null));
    check(positions.pins(List.of()).isEmpty(), "Destroy/reset clears positions");

    check(
        Photo.photoHeading(Json.createObjectBuilder().add("compass_angle", -90).build()) == 270,
        "Normalize recorded heading");
    check(
        Photo.photoHeading(Json.createObjectBuilder().add("compass_angle", 0).build()) == 0,
        "North is not missing");
    check(
        Photo.photoHeading(Json.createObjectBuilder().add("compass_angle", 999).build()) == null,
        "Reject invalid heading");
    check(
        Photo.photoHeading(Json.createObjectBuilder().add("compass_angle", "north").build())
            == null,
        "Reject nonnumeric heading");
    check(
        Photo.photoLocation(
                Json.createObjectBuilder()
                    .add("location_source", "place")
                    .add("loc", Json.createArrayBuilder().add(8).add(47))
                    .build())
            == null,
        "No place-coordinate fallback");

    BufferedImage legend = new BufferedImage(60, 32, BufferedImage.TYPE_INT_ARGB);
    Graphics2D legendGraphics = legend.createGraphics();
    PhotoPositions.paintLegend(legendGraphics, new Point(12, 16));
    legendGraphics.dispose();
    check((legend.getRGB(12, 16) & 0xFFFFFF) == 0xFFD98A, "Legend has one yellow photo marker");
    check(
        (legend.getRGB(34, 16) >>> 24) > 0 && legend.getRGB(0, 16) == 0,
        "Legend cone faces three o'clock");
    check(
        CoverageLayer.markerShape(Place.Source.OVERTURE, 20, 20, 6)
            instanceof java.awt.geom.Rectangle2D,
        "Overture marker is a clean square");
    BufferedImage image = new BufferedImage(80, 40, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = image.createGraphics();
    Shape north = PhotoPositions.paint(g, new Point(20, 20), preview, false);
    Shape east = PhotoPositions.paint(g, new Point(60, 20), selected, true);
    g.dispose();
    check((image.getRGB(20, 20) & 0xFFFFFF) == 0xFFD98A, "Unselected pale orange");
    check((image.getRGB(60, 20) & 0xFFFFFF) == 0x57F21E, "Selected neon green");
    check(north.contains(20, 8) && east.contains(74, 20), "Recorded heading and clickable arrow");

    for (int angle : new int[] {0, 90, 180, 270}) {
      BufferedImage cardinal = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
      Graphics2D draw = cardinal.createGraphics();
      Shape hit =
          PhotoPositions.paint(
              draw, new Point(50, 50), photo("direction", new LatLon(47, 8), (double) angle), true);
      draw.dispose();
      double radians = Math.toRadians(angle);
      int forwardX = 50 + (int) Math.round(22 * Math.sin(radians)),
          forwardY = 50 - (int) Math.round(22 * Math.cos(radians));
      int backwardX = 100 - forwardX, backwardY = 100 - forwardY;
      check(
          (cardinal.getRGB(forwardX, forwardY) >>> 24) > 0
              && cardinal.getRGB(backwardX, backwardY) == 0,
          "Fan extends forward, never behind camera at " + angle);
      check(hit.contains(forwardX, forwardY), "Fan interior remains clickable at " + angle);
      // The fan must widen away from the camera, not taper to an arrow tip.
      double sideX = Math.cos(radians), sideY = Math.sin(radians);
      check(
          (cardinal.getRGB(
                      forwardX + (int) Math.round(8 * sideX),
                      forwardY + (int) Math.round(8 * sideY))
                  >>> 24)
              > 0,
          "Far end widens around bearing at " + angle);
    }
    SwingUtilities.invokeAndWait(
        () -> {
          PresetLabel label = new PresetLabel();
          Place sample =
              new Place(
                  "sample",
                  new LatLon(47, 8),
                  "",
                  "",
                  "Church",
                  "Church",
                  0,
                  Place.Source.FOTOSHI,
                  List.of(),
                  Map.of("amenity", "place_of_worship"));
          label.place(sample);
          check(
              javax.swing.text.StyleConstants.isBold(
                  label.getStyledDocument().getCharacterElement(0).getAttributes()),
              "Category is bold");
          if (label.getText().length() > sample.category().length())
            check(
                !javax.swing.text.StyleConstants.isBold(
                    label
                        .getStyledDocument()
                        .getCharacterElement(sample.category().length() + 3)
                        .getAttributes()),
                "Tags are regular weight");
          PhotoCanvas photoCanvas = new PhotoCanvas();
          photoCanvas.setSize(100, 100);
          photoCanvas.setImage(new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB));
          photoCanvas.setCropMode(true);
          int[] callbacks = {0, 0};
          photoCanvas.onCropChanged(() -> callbacks[0]++);
          photoCanvas.onEnlarge(() -> callbacks[1]++);
          photoCanvas.dispatchEvent(
              new java.awt.event.MouseEvent(
                  photoCanvas, java.awt.event.MouseEvent.MOUSE_PRESSED, 0, 0, 10, 10, 1, false));
          photoCanvas.dispatchEvent(
              new java.awt.event.MouseEvent(
                  photoCanvas, java.awt.event.MouseEvent.MOUSE_DRAGGED, 0, 0, 40, 40, 1, false));
          photoCanvas.dispatchEvent(
              new java.awt.event.MouseEvent(
                  photoCanvas, java.awt.event.MouseEvent.MOUSE_RELEASED, 0, 0, 40, 40, 1, false));
          var originalCrop = photoCanvas.crop();
          for (int click = 1; click <= 2; click++) {
            photoCanvas.dispatchEvent(
                new java.awt.event.MouseEvent(
                    photoCanvas,
                    java.awt.event.MouseEvent.MOUSE_PRESSED,
                    0,
                    0,
                    70,
                    70,
                    click,
                    false));
            photoCanvas.dispatchEvent(
                new java.awt.event.MouseEvent(
                    photoCanvas,
                    java.awt.event.MouseEvent.MOUSE_RELEASED,
                    0,
                    0,
                    70,
                    70,
                    click,
                    false));
            photoCanvas.dispatchEvent(
                new java.awt.event.MouseEvent(
                    photoCanvas,
                    java.awt.event.MouseEvent.MOUSE_CLICKED,
                    0,
                    0,
                    70,
                    70,
                    click,
                    false));
          }
          check(
              originalCrop.equals(photoCanvas.crop()) && callbacks[0] == 1 && callbacks[1] == 1,
              "Double-click enlargement preserves OCR crop and does not trigger extraction reset");
          photoCanvas.zoomAt(2, new Point(50, 50));
          check(
              photoCanvas.zoom() == 2 && originalCrop.equals(photoCanvas.crop()),
              "Zoom preserves exact normalized OCR crop");
          var beforeZoom = photoCanvas.photoBounds();
          Point anchor = new Point(65, 60);
          double sourceX = (anchor.x - beforeZoom.x) / beforeZoom.width;
          photoCanvas.zoomAt(1.25, anchor);
          var afterZoom = photoCanvas.photoBounds();
          check(
              Math.abs((anchor.x - afterZoom.x) / afterZoom.width - sourceX) < 1e-9,
              "Zoom stays anchored under pointer");
          photoCanvas.dispatchEvent(
              new java.awt.event.MouseWheelEvent(
                  photoCanvas,
                  java.awt.event.MouseEvent.MOUSE_WHEEL,
                  0,
                  0,
                  50,
                  50,
                  0,
                  false,
                  java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL,
                  1,
                  -1));
          check(
              photoCanvas.zoom() > 2.5 && originalCrop.equals(photoCanvas.crop()),
              "Wheel zoom preserves selection");
          photoCanvas.zoomAt(1000, anchor);
          check(photoCanvas.zoom() == 16, "Zoom is bounded");
          photoCanvas.zoomAt(.0001, anchor);
          check(
              photoCanvas.zoom() == 1 && originalCrop.equals(photoCanvas.crop()),
              "Zoom out returns to fit without losing crop");
          photoCanvas.zoomAt(2, new Point(50, 50));
          photoCanvas.dispatchEvent(
              new java.awt.event.MouseEvent(
                  photoCanvas,
                  java.awt.event.MouseEvent.MOUSE_PRESSED,
                  0,
                  0,
                  30,
                  30,
                  1,
                  false,
                  java.awt.event.MouseEvent.BUTTON1));
          photoCanvas.dispatchEvent(
              new java.awt.event.MouseEvent(
                  photoCanvas, java.awt.event.MouseEvent.MOUSE_DRAGGED, 0, 0, 70, 70, 1, false));
          check(
              Math.abs(photoCanvas.crop().width - .2) < 1e-9,
              "Crop after zoom uses source coordinates, not viewport coordinates");
          var cropBeforePan = photoCanvas.crop();
          photoCanvas.dispatchEvent(
              new java.awt.event.MouseEvent(
                  photoCanvas,
                  java.awt.event.MouseEvent.MOUSE_PRESSED,
                  0,
                  java.awt.event.InputEvent.SHIFT_DOWN_MASK,
                  50,
                  50,
                  1,
                  false,
                  java.awt.event.MouseEvent.BUTTON1));
          photoCanvas.dispatchEvent(
              new java.awt.event.MouseEvent(
                  photoCanvas,
                  java.awt.event.MouseEvent.MOUSE_DRAGGED,
                  0,
                  java.awt.event.InputEvent.SHIFT_DOWN_MASK,
                  60,
                  60,
                  1,
                  false));
          check(cropBeforePan.equals(photoCanvas.crop()), "Pan preserves source crop");
          photoCanvas.setImage(new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB));
          check(
              photoCanvas.zoom() == 1 && photoCanvas.crop() == null,
              "Photo change resets zoom, pan and crop");
          JButton[] buttons = new JButton[7];
          for (int i = 0; i < buttons.length; i++)
            buttons[i] = new JButton(i == 0 ? "Simplify map (Ctrl+W)" : "Action " + i);
          buttons[6].setVisible(false);
          ViewerActions panel = new ViewerActions(buttons);
          for (int width : new int[] {280, 480, 532, 900}) {
            panel.setSize(width, panel.getPreferredSize().height);
            panel.setSize(width, panel.getPreferredSize().height);
            panel.doLayout();
            int bottom = 0;
            for (int i = 0; i < 6; i++) {
              Rectangle bounds = buttons[i].getBounds();
              check(
                  new Rectangle(0, 0, width, panel.getHeight()).contains(bounds),
                  "Button inside adaptive grid");
              check(bounds.width >= buttons[i].getPreferredSize().width, "No label clipping");
              bottom = Math.max(bottom, bounds.y + bounds.height);
              for (int j = 0; j < i; j++)
                check(!bounds.intersects(buttons[j].getBounds()), "No overlap");
            }
            check(bottom == panel.getHeight(), "No unused hidden reload row");
          }
          JButton placeZoom = new JButton("Zoom to place"),
              photoZoom = new JButton("Zoom to photo"),
              simplify = new JButton("Simplify map (Ctrl+W)");
          ViewerActions narrow = new ViewerActions(placeZoom, photoZoom, simplify);
          int pairWidth =
              placeZoom.getPreferredSize().width + photoZoom.getPreferredSize().width + 6;
          narrow.setSize(pairWidth, narrow.getPreferredSize().height);
          narrow.setSize(pairWidth, narrow.getPreferredSize().height);
          narrow.doLayout();
          check(
              placeZoom.getY() == photoZoom.getY() && simplify.getY() > photoZoom.getY(),
              "Short controls share a row even with a longer button below");
          buttons[6].setVisible(true);
          panel.setSize(532, panel.getPreferredSize().height);
          panel.doLayout();
          check(buttons[6].getWidth() == 532, "Reload fills last row when visible");
        });
    System.out.println(
        "PHOTO_POSITIONS_TEST_PASS: camera metadata, identity/page bounds, colors/directions and"
            + " responsive action grid");
  }

  static Photo photo(String id, LatLon loc, Double heading) {
    return new Photo(id, "tester", "2026-11-08", "day", "CC BY", "", "", "", loc, heading);
  }

  static Place place(String fid, List<Photo> photos) {
    return new Place(
        fid,
        new LatLon(47.01, 8.01),
        "",
        "",
        "Fixture",
        "",
        photos.size(),
        Place.Source.FOTOSHI,
        photos,
        Map.of());
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
