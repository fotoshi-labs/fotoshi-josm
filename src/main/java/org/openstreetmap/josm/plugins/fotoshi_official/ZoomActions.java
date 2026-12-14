// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.util.List;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.data.osm.visitor.BoundingXYVisitor;
import org.openstreetmap.josm.gui.MainApplication;

/** Explicit navigation only; never changes OSM selection or downloads/edits data. */
final class ZoomActions {
  private ZoomActions() {}

  static OsmPrimitive completeGeometry(Place place, DataSet data) {
    if (data == null || place.osmId().isBlank()) return null;
    var type =
        switch (place.osmId().charAt(0)) {
          case 'n' -> OsmPrimitiveType.NODE;
          case 'w' -> OsmPrimitiveType.WAY;
          default -> OsmPrimitiveType.RELATION;
        };
    var primitive = data.getPrimitiveById(Long.parseLong(place.osmId().substring(1)), type);
    if (primitive == null || primitive.isIncomplete() || primitive.isDeleted()) return null;
    if (primitive instanceof Way way && way.hasIncompleteNodes()) return null;
    if (primitive instanceof Relation relation && relation.hasIncompleteMembers()) return null;
    return primitive;
  }

  static void place(Place place) {
    if (MainApplication.getMap() == null) return;
    var primitive = completeGeometry(place, MainApplication.getLayerManager().getEditDataSet());
    BoundingXYVisitor bounds = new BoundingXYVisitor();
    if (primitive != null) bounds.computeBoundingBox(List.of(primitive));
    if (bounds.getBounds() != null && bounds.hasExtend()) {
      bounds.enlargeBoundingBoxLogarithmically();
      MainApplication.getMap().mapView.zoomTo(bounds);
    } else point(place.location());
  }

  static void point(LatLon location) {
    if (location == null || MainApplication.getMap() == null) return;
    BoundingXYVisitor bounds = new BoundingXYVisitor();
    bounds.visit(location);
    bounds.enlargeBoundingBox();
    MainApplication.getMap().mapView.zoomTo(bounds);
  }
}
