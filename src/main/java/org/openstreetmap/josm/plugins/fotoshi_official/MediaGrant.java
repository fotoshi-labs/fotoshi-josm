// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.Json;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.util.UUID;
import java.util.regex.Pattern;

/** Uses the public browsing budget. The client carries no signing key or account credentials. */
final class MediaGrant {
  static final int DETAIL_WIDTH = 2048;
  private static final String WEBSITE = "https://fotoshi.com";
  private static final String SESSION = UUID.randomUUID().toString().replace("-", "");
  private static final Pattern RENDITION =
      Pattern.compile("(/images/[A-Za-z0-9_-]+)-(640|1280|2048|2560)(\\.(?:jpeg|jpg|webp))");
  private static final Pattern REVISION =
      Pattern.compile("(?:^|&)v=([A-Za-z0-9%+:.\\-]{1,192})(?:&|$)");

  private MediaGrant() {}

  static String mediumUrl(String publicUrl) {
    URI uri = URI.create(Photo.publicUrl(publicUrl));
    var path = RENDITION.matcher(uri.getRawPath());
    if (!path.matches() || Integer.parseInt(path.group(2)) <= 1280) return publicUrl;
    String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
    return "https://cdn.fotoshi.com" + path.group(1) + "-1280" + path.group(3) + query;
  }

  static String detailFilename(String publicUrl) {
    var path = RENDITION.matcher(URI.create(Photo.publicUrl(publicUrl)).getRawPath());
    if (!path.matches() || !".jpeg".equals(path.group(3))) return null;
    return path.group(1).substring("/images/".length()) + "-" + DETAIL_WIDTH + ".jpeg";
  }

  static String issue(String publicUrl) throws IOException {
    String filename = detailFilename(publicUrl);
    if (filename == null) throw new IOException("Unsupported detail rendition");
    String grantUrl = WEBSITE + "/api/media/grant?filename=" + filename;
    String query = URI.create(publicUrl).getRawQuery();
    if (query != null) {
      var revision = REVISION.matcher(query);
      if (revision.find()) grantUrl += "&v=" + revision.group(1);
    }
    byte[] bytes = Network.postMediaGrant(grantUrl, WEBSITE, SESSION);
    try (var reader = Json.createReader(new ByteArrayInputStream(bytes))) {
      return checkedGrant(Photo.text(reader.readObject(), "url", ""), filename);
    }
  }

  static String checkedGrant(String value, String filename) throws IOException {
    URI uri = URI.create(value);
    if (!"https".equals(uri.getScheme())
        || !"cdn.fotoshi.com".equals(uri.getHost())
        || uri.getUserInfo() != null
        || uri.getPort() != -1
        || uri.getFragment() != null
        || !("/browse/images/" + filename).equals(uri.getRawPath())
        || uri.getRawQuery() == null
        || !Pattern.compile("(?:^|&)Signature=(?:[A-Za-z0-9_~\\-]|%7[Ee])+(?:&|$)")
            .matcher(uri.getRawQuery())
            .find()) {
      throw new IOException("Unexpected signed image URL");
    }
    return value;
  }
}
