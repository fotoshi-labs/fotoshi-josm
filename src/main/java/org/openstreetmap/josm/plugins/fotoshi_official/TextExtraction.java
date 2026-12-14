// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** OCR operates only on the exact public photo and user-drawn normalized crop. */
final class TextExtraction {
  private TextExtraction() {}

  record Result(String text, boolean unreadable) {}

  static Result extract(String photoId, Rectangle2D crop) throws IOException {
    var box =
        Json.createArrayBuilder()
            .add(crop.getX())
            .add(crop.getY())
            .add(crop.getWidth())
            .add(crop.getHeight());
    String body =
        Json.createObjectBuilder().add("photo_id", photoId).add("box", box).build().toString();
    byte[] bytes = Network.post(Place.BASE + "/ocr", body.getBytes(StandardCharsets.UTF_8), 40_000);
    return parse(bytes, photoId);
  }

  static Result parse(byte[] bytes, String expectedPhotoId) {
    JsonObject result = Place.read(bytes);
    if (!expectedPhotoId.equals(Photo.text(result, "photo_id", ""))) {
      throw new IllegalArgumentException("OCR photo identity mismatch");
    }
    if (!(result.get("text") instanceof jakarta.json.JsonString text)
        || text.getString().length() > 6000
        || !(result.get("has_unreadable_text") instanceof jakarta.json.JsonValue unreadable)
        || (unreadable != jakarta.json.JsonValue.TRUE
            && unreadable != jakarta.json.JsonValue.FALSE)) {
      throw new IllegalArgumentException("Invalid extracted text");
    }
    return new Result(text.getString(), unreadable == jakarta.json.JsonValue.TRUE);
  }
}
