// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.awt.geom.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class CoreTest {
  private CoreTest() {}

  public static void main(String[] args) throws Exception {
    check(
        PhotoTagLookup.ids(
                Map.of(
                    "fotoshi",
                    " first ; second",
                    "image:fotoshi",
                    "second;third;bad/id",
                    "fotoshi:photo",
                    "legacy"))
            .equals(java.util.List.of("first", "second", "legacy", "third")),
        "Parse current and legacy photo tags, ordered and unique");
    var lookupCalls = new java.util.concurrent.atomic.AtomicInteger();
    byte[] lookupBody =
        """
[{"fid":"place-lookup","geom":{"x":8,"y":47},"osm_type":"w","osm_id":"123","images":[{"oid":"photo-lookup","fid":"place-lookup"}]}]
"""
            .getBytes(StandardCharsets.UTF_8);
    var lookup =
        new PhotoTagLookup(
            url -> {
              lookupCalls.incrementAndGet();
              if (url.contains("oid=photo-lookup&")) return lookupBody;
              return "[]".getBytes(StandardCharsets.UTF_8);
            });
    var resolved = lookup.resolve("photo-lookup").orElseThrow();
    check(
        resolved.fid().equals("place-lookup") && resolved.osmId().equals("w123"),
        "Resolve exact photo to place");
    check(
        lookup.resolve("photo-lookup").orElseThrow().fid().equals(resolved.fid())
            && lookupCalls.get() == 1,
        "Repeated selection needs no lookup");
    check(
        lookup.resolve("missing").isEmpty()
            && lookup.resolve("missing").isEmpty()
            && lookupCalls.get() == 2,
        "Missing photo cached");
    lookup.forget("missing");
    check(
        lookup.resolve("missing").isEmpty() && lookupCalls.get() == 3,
        "Explicit reload rechecks negative cache");
    try {
      PhotoTagLookup.parse(lookupBody, "unrelated");
      throw new AssertionError("Unrelated photo accepted");
    } catch (java.io.IOException expected) {
    }
    var retryCalls = new java.util.concurrent.atomic.AtomicInteger();
    var transientLookup =
        new PhotoTagLookup(
            url -> {
              if (retryCalls.incrementAndGet() == 1)
                throw new Network.HttpFailure(429, "Rate limited");
              return lookupBody;
            });
    try {
      transientLookup.resolve("photo-lookup");
      throw new AssertionError("Rate limit ignored");
    } catch (Network.HttpFailure expected) {
    }
    check(
        transientLookup.resolve("photo-lookup").isPresent() && retryCalls.get() == 2,
        "Transient error remains retryable");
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
    var observations =
        PhotoEvidence.parse(
            Place.read(
                """
                {"shelter":"visible","surface":"paved","highway":"visible",
                 "opening_hours":"visible","bench":null,"handrail":"no","unknown":"yes"}
                """
                    .getBytes(StandardCharsets.UTF_8)));
    check(
        observations.equals(
            Map.of(
                "shelter",
                "visible",
                "surface",
                "paved",
                "highway",
                "visible",
                "opening_hours",
                "visible")),
        "Only known positive gallery evidence survives");
    check(PhotoEvidence.parse(jakarta.json.JsonValue.NULL).isEmpty(), "Null evidence is absent");
    var shelter = new PhotoEvidence.Observation("shelter", observations.get("shelter"));
    check(
        !shelter.agrees(null) && shelter.agrees("yes") && !shelter.agrees("no"),
        "Shelter compares with current OSM tag without inferring a negative");
    var surface = new PhotoEvidence.Observation("surface", observations.get("surface"));
    check(surface.agrees("asphalt") && !surface.agrees("gravel"), "Broad surface agreement");
    GalleryHistory history = new GalleryHistory();
    check(history.previous("") == null, "First gallery page has no predecessor");
    check(history.next("", "second", 100).offset() == 100, "100-photo page offset");
    check(history.next("second", "third", 30).offset() == 130, "Variable page sizes");
    check(history.previous("third").offset() == 100, "Previous page preserves actual offset");
    check(history.previous("second").offset() == 0, "Return to first page");
    check(history.next("", "replacement", 27).offset() == 27, "Reloaded page length");
    check(!history.contains("third"), "Forward navigation discards stale cursors");
    history.reset();
    check(history.size() == 1 && !history.contains("replacement"), "Photo/place reset");
    javax.swing.JLabel metadata = PlainText.label();
    metadata.setText("<html><img src='https://invalid.example/image'>");
    check(
        metadata.getClientProperty(javax.swing.plaf.basic.BasicHTML.propertyKey) == null,
        "Metadata title never creates an HTML view");
    String unsafe = "<html><img src='https://invalid.example/image'> & name";
    check(!PlainText.tooltip(unsafe).contains("<img"), "Tooltip escapes external HTML");
    check(PlainText.tooltip(unsafe).contains("&amp;"), "Tooltip escapes ampersands");
    check(PlainText.tooltip(null) == null, "Empty tooltip remains empty");
    check(
        PlainText.message(unsafe).getText().equals(unsafe), "Confirmation preserves literal text");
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
    var first = new org.openstreetmap.josm.data.Bounds(0, 0, .5, .5);
    var overlap = new org.openstreetmap.josm.data.Bounds(.1, .1, .2, .2);
    var disjoint = new org.openstreetmap.josm.data.Bounds(1, 1, 1.1, 1.1);
    check(
        !ReviewBounds.exceedsLimit(ReviewBounds.regions(java.util.List.of(first, overlap))),
        "Review cap counts overlapping downloads once");
    check(
        ReviewBounds.exceedsLimit(ReviewBounds.regions(java.util.List.of(first, disjoint))),
        "Review cap counts disjoint regions");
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
    var compact =
        Photo.fromOverlay(
            jakarta.json.Json.createObjectBuilder()
                .add("oid", "photo123")
                .add("creator_name", "Display Name")
                .add("username", "strabo")
                .add("captured_at", "2026-06-03T09:10:00Z")
                .add("license", "CC-BY-4.0")
                .add("display_url", "https://cdn.fotoshi.com/images/photo123-1280.jpeg")
                .build());
    check(
        compact.compactMetadata().equals("@strabo | 2026-06-03 | CC-BY"),
        "Compact metadata uses actual username rather than display name");
    check(compact.profileUrl().equals("https://fotoshi.com/user/strabo"), "Canonical profile link");
    for (String handle : java.util.List.of("anon", "", "../admin", "x/y", "x?next=evil")) {
      Photo invalidProfile = new Photo("id", "creator", "", "", "", "", "", "", null, null, handle);
      check(invalidProfile.profileUrl().isEmpty(), "No anonymous or malformed profile link");
    }
    var coarse =
        new Photo(
            "id",
            "Display Name",
            "2026-06-03",
            "month",
            "CC-BY-SA-4.0",
            "",
            "",
            "",
            null,
            null,
            "");
    check(
        coarse.compactMetadata().equals("Display Name | 2026-06 | CC-BY-SA"),
        "No invented handle or capture-day precision");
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
    check("2026-10-03".equals(photo.surveyDate()), "Legacy timestamp supplies exact survey date");
    var malformedCapture =
        Photo.fromOverlay(
            jakarta.json.Json.createObjectBuilder()
                .add("oid", "bad-date-photo")
                .add("captured_at", "2026-10-03Tbad")
                .add("display_url", "https://cdn.fotoshi.com/images/bad-date-photo-1280.jpeg")
                .build());
    check(
        malformedCapture.surveyDate().isEmpty(),
        "Malformed capture timestamp is not a survey date");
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
