// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;

/** Only recorded camera locations; no target/place fallback or invented field of view. */
final class PhotoPositions {
  static final Color NORMAL = new Color(0xFFD98A);
  static final Color SELECTED = new Color(0x57F21E);

  record Pin(Place place, Photo photo) {}

  record Gallery(Place place, List<Photo> photos, String selectedId) {
    Gallery {
      photos = List.copyOf(photos);
    }
  }

  private Gallery gallery = new Gallery(null, List.of(), null);

  void update(Gallery update) {
    gallery = update;
  }

  String selectedId() {
    return gallery.selectedId();
  }

  List<Pin> pins(List<Place> places) {
    Map<String, Pin> pins = new LinkedHashMap<>();
    if (gallery.place() != null)
      for (Photo photo : gallery.photos())
        if (photo.location() != null) pins.put(photo.id(), new Pin(gallery.place(), photo));
    List<Pin> ordered = new ArrayList<>(pins.values());
    ordered.sort(Comparator.comparing(pin -> pin.photo().id().equals(gallery.selectedId())));
    return List.copyOf(ordered);
  }

  /** One unselected camera marker, with the same direction cue as the map, pointing east. */
  static void paintLegend(Graphics2D graphics, Point point) {
    Photo marker = new Photo("legend", "", "", "", "", "", "", "", null, 90.0);
    paint(graphics, point, marker, false);
  }

  static Shape paint(Graphics2D graphics, Point point, Photo photo, boolean selected) {
    Graphics2D g = (Graphics2D) graphics.create();
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      double radius = selected ? 6 : 4.5;
      Area marker = new Area(new Ellipse2D.Double(-radius, -radius, radius * 2, radius * 2));
      if (photo.heading() != null) {
        // A direction cue, not a claimed camera field of view. The broad wedge is readable at map
        // scale.
        double reach = selected ? 32 : 27;
        Shape cone = new Arc2D.Double(-reach, -reach, reach * 2, reach * 2, 60, 60, Arc2D.PIE);
        Shape direction =
            AffineTransform.getRotateInstance(Math.toRadians(photo.heading()))
                .createTransformedShape(cone);
        g.translate(point.x, point.y);
        g.setColor(
            new Color(
                (selected ? SELECTED : NORMAL).getRed(),
                (selected ? SELECTED : NORMAL).getGreen(),
                (selected ? SELECTED : NORMAL).getBlue(),
                90));
        g.fill(direction);
        g.translate(-point.x, -point.y);
        marker.add(new Area(direction));
      }
      Shape positioned =
          AffineTransform.getTranslateInstance(point.x, point.y).createTransformedShape(marker);
      Shape dot = new Ellipse2D.Double(point.x - radius, point.y - radius, radius * 2, radius * 2);
      g.setColor(selected ? SELECTED : NORMAL);
      g.fill(dot);
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(1.5f));
      g.draw(dot);
      Area hit = new Area(new Ellipse2D.Double(point.x - 10, point.y - 10, 20, 20));
      hit.add(new Area(positioned));
      hit.add(new Area(new BasicStroke(7).createStrokedShape(positioned)));
      return hit;
    } finally {
      g.dispose();
    }
  }
}
