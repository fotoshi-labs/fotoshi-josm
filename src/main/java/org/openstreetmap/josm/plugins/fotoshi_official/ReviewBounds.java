// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import org.openstreetmap.josm.data.Bounds;

final class ReviewBounds {
  private static final double MAX_AREA = 0.25;

  private ReviewBounds() {}

  static List<Bounds> regions(Collection<Bounds> downloaded) {
    List<Bounds> result = new ArrayList<>();
    for (Bounds bounds : downloaded) {
      if (bounds.isCollapsed()) continue;
      if (bounds.crosses180thMeridian()) {
        if (bounds.getMinLon() < 180)
          result.add(new Bounds(bounds.getMinLat(), bounds.getMinLon(), bounds.getMaxLat(), 180));
        if (bounds.getMaxLon() > -180)
          result.add(new Bounds(bounds.getMinLat(), -180, bounds.getMaxLat(), bounds.getMaxLon()));
      } else result.add(new Bounds(bounds));
    }
    return result.stream().distinct().toList();
  }

  static boolean exceedsLimit(List<Bounds> regions) {
    if (regions.size() > 128) return true;
    var edges =
        regions.stream()
            .flatMapToDouble(b -> java.util.stream.DoubleStream.of(b.getMinLon(), b.getMaxLon()))
            .distinct()
            .sorted()
            .toArray();
    double area = 0;
    for (int i = 1; i < edges.length; i++) {
      double west = edges[i - 1], east = edges[i];
      var spans =
          regions.stream()
              .filter(b -> b.getMinLon() <= west && b.getMaxLon() >= east)
              .sorted(Comparator.comparingDouble(Bounds::getMinLat))
              .toList();
      double end = -90;
      for (Bounds region : spans) {
        area += (east - west) * Math.max(0, region.getMaxLat() - Math.max(end, region.getMinLat()));
        if (area > MAX_AREA + 1e-10) return true;
        end = Math.max(end, region.getMaxLat());
      }
    }
    return false;
  }
}
