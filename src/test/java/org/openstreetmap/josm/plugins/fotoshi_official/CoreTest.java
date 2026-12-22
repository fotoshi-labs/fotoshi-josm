// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.geom.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class CoreTest {
  private CoreTest() {}

  public static void main(String[] args) throws Exception {
    javax.swing.SwingUtilities.invokeAndWait(
        () -> {
          var table = new TagReviewTable(Map.of("landuse", "flowerbed"));
          table.setValueAt(false, 0, 0);
          var add = (javax.swing.JButton) table.panel().getComponent(2);
          add.doClick();
          table.setValueAt("natural", 1, 1);
          table.setValueAt("plant", 1, 2);
          var tags = table.values();
          check(tags.equals(Map.of("natural", "plant")), "Edited checked tags replace flowerbed");
          check(
              AddPlaceAction.supports(
                  tags, org.openstreetmap.josm.gui.tagging.presets.TaggingPresetType.NODE),
              "Plant can be created as point");
          check(
              !AddPlaceAction.supports(
                  tags, org.openstreetmap.josm.gui.tagging.presets.TaggingPresetType.CLOSEDWAY),
              "Plant cannot select nearby park area");
        });
    check(CoverageTile.typedOsmId("43373145", "w").equals("w43373145"), "typed tile identity");
    check(CoverageTile.typedOsmId("43373145", "").isEmpty(), "never guess bare identity");
    check(
        CoverageTile.typedOsmId("99999999999999999999999", "n").isEmpty(),
        "reject overflowing OSM ID");
    check(CoverageTile.x(0, 14) == 8192, "tile x");
    check(CoverageTile.y(0, 14) == 8192, "tile y");
    var ll = CoverageTile.coordinate(8192, 8192, 14);
    check(Math.abs(ll.lat()) < 1e-8 && Math.abs(ll.lon()) < 1e-8, "tile inverse");

    check(
        ReportLinks.photo("https://www.fotoshi.com/photo/photo123", "photo123")
            .equals("https://www.fotoshi.com/photo/photo123?report=photo"),
        "canonical photo report link");
    check(
        ReportLinks.place("place1").equals("https://fotoshi.com/place/place1?report=place"),
        "exact place report link");
    try {
      ReportLinks.photo("https://evil.example/photo/photo123", "photo123");
      throw new AssertionError("External report destination accepted");
    } catch (IllegalArgumentException expected) {
    }
    try {
      ReportLinks.photo("https://fotoshi.com/photo/other", "photo123");
      throw new AssertionError("Mismatched photo report accepted");
    } catch (IllegalArgumentException expected) {
    }
    var bounds = PhotoCanvas.imageBounds(800, 600, 1000, 500);
    check(bounds.equals(new Rectangle2D.Double(0, 100, 800, 400)), "letterbox");
    var crop = PhotoCanvas.crop(bounds, new Point(200, 200), new Point(600, 400));
    check(crop.equals(new Rectangle2D.Double(.25, .25, .5, .5)), "normalized crop");
    check(
        PhotoCanvas.crop(bounds, new Point(0, 0), new Point(800, 80)) == null,
        "letterbox excluded");
    check(
        PhotoCanvas.crop(bounds, new Point(600, 400), new Point(200, 200)).equals(crop),
        "reverse drag");
    for (String bad :
        java.util.List.of(
            "http://cdn.fotoshi.com/images/a.jpeg",
            "https://evil.example/images/a.jpeg",
            "https://cdn.fotoshi.com/originals/a.jpeg",
            "https://cdn.fotoshi.com:443/images/a.jpeg",
            "https://cdn.fotoshi.com/images/../originals/a.jpeg")) {
      try {
        Photo.publicUrl(bad);
        throw new AssertionError("Accepted unsafe image URL");
      } catch (IllegalArgumentException expected) {
      }
    }
    String largePhoto = "https://cdn.fotoshi.com/images/photo-123-2560.jpeg?v=rev";
    check(
        MediaGrant.mediumUrl(largePhoto)
            .equals("https://cdn.fotoshi.com/images/photo-123-1280.jpeg?v=rev"),
        "large default becomes 1280 with its revision");
    check(MediaGrant.detailFilename(largePhoto).equals("photo-123-2048.jpeg"), "exact detail name");
    String signed =
        "https://cdn.fotoshi.com/browse/images/photo-123-2048.jpeg?Signature=example%7E_";
    check(
        MediaGrant.checkedGrant(signed, "photo-123-2048.jpeg").equals(signed), "signed detail URL");
    for (String badGrant :
        java.util.List.of(
            signed.replace("2048", "2560"),
            signed.replace("cdn.fotoshi.com", "evil.test"),
            signed.replace("Signature", "Other"))) {
      try {
        MediaGrant.checkedGrant(badGrant, "photo-123-2048.jpeg");
        throw new AssertionError("Wrong detail grant accepted");
      } catch (java.io.IOException expected) {
      }
    }
    String json =
        """
{"version":"osm_overlay_v1","place":{"fid":"place1","loc":[8.5,47.3],"osm_type":null,"osm_id":null,"overture_id":"gers1","category":"Cafe","tags":{"primary":{"amenity":"cafe"}},"image_count":1,"images":[{"oid":"photo123","creator_name":null,"username":"mapper","captured_at":"2026-10-03T12:30:00Z","license":"CC-BY-4.0","display_url":"https://cdn.fotoshi.com/images/photo123-1280.jpeg","thumbnail_url":"https://cdn.fotoshi.com/thumbnails/photo123.jpeg","fotoshi_url":"https://fotoshi.com/photo/photo123"}]}}
""";
    var pageJson =
        jakarta.json.Json.createObjectBuilder(Place.read(json.getBytes(StandardCharsets.UTF_8)))
            .add(
                "pagination",
                jakarta.json.Json.createObjectBuilder().add("next_cursor", "next_page"))
            .build()
            .toString();
    check(
        GalleryPage.parse(pageJson.getBytes(StandardCharsets.UTF_8), "place1")
            .nextCursor()
            .equals("next_page"),
        "bounded gallery cursor");
    try {
      GalleryPage.parse(
          pageJson.replace("next_page", "https://evil.example/").getBytes(StandardCharsets.UTF_8),
          "place1");
      throw new AssertionError("Arbitrary pagination URL accepted");
    } catch (IllegalArgumentException expected) {
    }
    String recognized =
        "{\"photo_id\":\"photo123\",\"text\":\"Café\",\"has_unreadable_text\":false}";
    check(
        TextExtraction.parse(recognized.getBytes(StandardCharsets.UTF_8), "photo123")
            .text()
            .equals("Café"),
        "Unicode OCR result");
    try {
      TextExtraction.parse(recognized.getBytes(StandardCharsets.UTF_8), "anotherPhoto");
      throw new AssertionError("Mismatched OCR photo accepted");
    } catch (IllegalArgumentException expected) {
    }
    Place place = Place.detail(json.getBytes(StandardCharsets.UTF_8), "place1");
    check(place.source() == Place.Source.OVERTURE, "Overture identity wins over Fotoshi tags");
    check(Place.classify("n123", "gers1", true) == Place.Source.OSM, "OSM link wins over Overture");
    check(Place.classify("", "", true) == Place.Source.FOTOSHI, "UGP without OSM/GERS");
    check(Place.classify("", "", false) == Place.Source.UNKNOWN, "do not invent UGP provenance");
    check(
        !Place.Source.OVERTURE.color.equals(Place.Source.FOTOSHI.color), "distinct source colors");
    check(place.sourceLabel().startsWith("Overture"), "Overture source remains visible");
    var image =
        jakarta.json.Json.createObjectBuilder()
            .add("loc", jakarta.json.Json.createArrayBuilder().add(8.501).add(47.301))
            .add("target_loc", jakarta.json.Json.createArrayBuilder().add(8.5).add(47.3))
            .build();
    check(
        Photo.photoLocation(image).lon() == 8.501,
        "zoom photo uses recorded photo position, not target");
    check(
        Photo.photoLocation(
                jakarta.json.Json.createObjectBuilder(image)
                    .add("location_source", "place")
                    .build())
            == null,
        "no camera zoom from explicit place fallback");
    check(
        Photo.photoLocation(jakarta.json.Json.createObjectBuilder().build()) == null,
        "unknown photo position stays unavailable");
    Photo photo = place.photos().getFirst();
    check(photo.creator().equals("mapper"), "null creator fallback");
    check(photo.captured().equals("2026-10-03"), "do not display exact capture timestamp");
    check(photo.precision().equals("unspecified"), "do not invent source date precision");
    check(
        photo.websiteUrl().equals("https://fotoshi.com/photo/photo123"),
        "API canonical website link");
    try {
      Place.detail(json.getBytes(StandardCharsets.UTF_8), "otherPlace");
      throw new AssertionError("Wrong place accepted");
    } catch (IllegalArgumentException expected) {
    }
    check(
        Place.tile(
                "{\"version\":\"osm_overlay_v1\",\"places\":[]}".getBytes(StandardCharsets.UTF_8))
            .isEmpty(),
        "empty place tile");
    String noPhotos =
        "{\"version\":\"osm_overlay_v1\",\"places\":[{\"fid\":\"empty\",\"loc\":[8,47],\"image_count\":0}]}";
    check(
        Place.tile(noPhotos.getBytes(StandardCharsets.UTF_8)).isEmpty(),
        "only places with photographs");
    try {
      PhotoViewer.decodeImage(new byte[] {1, 2, 3});
      throw new AssertionError("Bad media accepted");
    } catch (java.io.IOException expected) {
    }
    var portrait =
        new java.awt.image.BufferedImage(2100, 4200, java.awt.image.BufferedImage.TYPE_INT_RGB);
    var encoded = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(portrait, "png", encoded);
    portrait.flush();
    var decoded = PhotoViewer.decodeImage(encoded.toByteArray());
    check(
        decoded.getWidth() <= 1600 && decoded.getHeight() <= 1600,
        "subsample large portrait before full decode");
    decoded.flush();
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    var server =
        com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          calls.incrementAndGet();
          int status = Integer.parseInt(exchange.getRequestURI().getPath().substring(1));
          byte[] body = "sample-body".getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status, body.length);
          try (var output = exchange.getResponseBody()) {
            output.write(body);
          }
        });
    server.start();
    try {
      for (int status : new int[] {400, 401, 403, 404, 409, 422, 429, 500, 503, 302}) {
        int before = calls.get();
        try {
          Network.get(
              "http://127.0.0.1:" + server.getAddress().getPort() + "/" + status, null, 100);
          throw new AssertionError("Accepted HTTP " + status);
        } catch (java.io.IOException expected) {
          check(calls.get() == before + 1, "no automatic retry or redirect");
        }
      }
      try {
        Network.get("http://127.0.0.1:" + server.getAddress().getPort() + "/200", null, 2);
        throw new AssertionError("Body limit ignored");
      } catch (java.io.IOException expected) {
      }
    } finally {
      server.stop(0);
    }
    System.out.println(
        "CoreTest passed: tile identity/coordinates, crop, URL/privacy, metadata, malformed media,"
            + " HTTP fault/no-retry matrix, body cap");
  }

  private static void check(boolean value, String label) {
    if (!value) throw new AssertionError(label);
  }
}
