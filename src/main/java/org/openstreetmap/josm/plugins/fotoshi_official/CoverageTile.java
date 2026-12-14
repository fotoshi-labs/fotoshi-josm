// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import org.openstreetmap.josm.data.coor.LatLon;

/** Bounded slippy-tile addressing and explicit typed OSM identities. */
final class CoverageTile {
  record Key(int z, int x, int y, String kind) {}

  static String typedOsmId(String id, String type) {
    if (id.matches("[nwr][1-9][0-9]*")) {
      try {
        return Long.parseLong(id.substring(1)) > 0 ? id : "";
      } catch (NumberFormatException e) {
        return "";
      }
    }
    String prefix =
        switch (type) {
          case "n", "node" -> "n";
          case "w", "way" -> "w";
          case "r", "relation" -> "r";
          default -> "";
        };
    if (prefix.isEmpty() || !id.matches("[1-9][0-9]*")) return "";
    try {
      return Long.parseLong(id) > 0 ? prefix + id : "";
    } catch (NumberFormatException e) {
      return "";
    }
  }

  static int x(double lon, int z) {
    return (int) Math.floor((lon + 180) / 360 * (1 << z));
  }

  static int y(double lat, int z) {
    double rad = Math.toRadians(Math.max(-85.05112878, Math.min(85.05112878, lat)));
    return (int)
        Math.floor((1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2 * (1 << z));
  }

  static LatLon coordinate(double x, double y, int z) {
    double n = Math.scalb(1, z);
    return new LatLon(
        Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y / n)))), x / n * 360 - 180);
  }
}
