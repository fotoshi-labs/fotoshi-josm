// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.Json;
import jakarta.json.JsonString;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

/** Adapts the editor TileJSON contract to the single-source style understood by native JOSM MVT. */
final class EditorTileJson {
  private EditorTileJson() {}

  static Path loadStyle(String url, int maxZoom) throws IOException {
    URI metadata = endpoint(url, true);
    var document = Place.read(Network.get(metadata.toString(), null, 128_000));
    var templates = document.getJsonArray("tiles");
    if (document.getInt("minzoom", -1) != 14
        || document.getInt("maxzoom", -1) != maxZoom
        || !"xyz".equals(document.getString("scheme", "xyz"))
        || templates == null
        || templates.size() != 1
        || !(templates.getFirst() instanceof JsonString tile))
      throw new IOException("Expected one XYZ vector tile template for the configured zoom range");
    String template = tile.getString();
    if (!template.contains("{z}") || !template.contains("{x}") || !template.contains("{y}"))
      throw new IOException("Incomplete tile template");
    String absolute =
        metadata
            .resolve(template.replace("{", "%7B").replace("}", "%7D"))
            .toASCIIString()
            .replace("%7B", "{")
            .replace("%7D", "}");
    endpoint(
        absolute.replace("{z}", "14").replace("{x}", "0").replace("{y}", "0"), loopback(metadata));
    return writeStyle(absolute, maxZoom);
  }

  static Path writeStyle(String absolute, int maxZoom) throws IOException {
    var source =
        Json.createObjectBuilder()
            .add("type", "vector")
            .add("tiles", Json.createArrayBuilder().add(absolute))
            .add("minzoom", 14)
            .add("maxzoom", maxZoom);
    var style =
        Json.createObjectBuilder()
            .add("version", 8)
            .add("sources", Json.createObjectBuilder().add("fotoshi", source))
            .add(
                "layers",
                Json.createArrayBuilder()
                    .add(
                        Json.createObjectBuilder()
                            .add("id", "coverage")
                            .add("type", "line")
                            .add("source", "fotoshi")
                            .add("source-layer", maxZoom == 14 ? "coverage" : "geometry")))
            .build();
    Path path = Files.createTempFile("fotoshi-vector-source-", ".json");
    path.toFile().deleteOnExit();
    return Files.writeString(path, style.toString());
  }

  private static URI endpoint(String url, boolean allowLoopback) throws IOException {
    URI uri = URI.create(url);
    if (uri.getHost() == null
        || uri.getUserInfo() != null
        || uri.getFragment() != null
        || !("https".equals(uri.getScheme())
            || allowLoopback && "http".equals(uri.getScheme()) && loopback(uri)))
      throw new IOException("Expected HTTPS or a loopback fixture URL");
    return uri;
  }

  private static boolean loopback(URI uri) {
    return "localhost".equals(uri.getHost())
        || "127.0.0.1".equals(uri.getHost())
        || "[::1]".equals(uri.getHost());
  }
}
