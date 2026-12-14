// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.net.*;

/** Canonical website links open report UI; submission stays in the browser. */
final class ReportLinks {
  private ReportLinks() {}

  static String photo(String websiteUrl, String photoId) {
    URI uri = URI.create(websiteUrl);
    if (!"https".equals(uri.getScheme())
        || !("fotoshi.com".equals(uri.getHost()) || "www.fotoshi.com".equals(uri.getHost()))
        || uri.getPort() != -1
        || uri.getUserInfo() != null
        || !photoId.matches("[A-Za-z0-9_-]{1,100}")
        || !uri.getPath().equals("/photo/" + photoId))
      throw new IllegalArgumentException("Invalid selected photo website URL");
    try {
      return new URI(uri.getScheme(), uri.getAuthority(), uri.getPath(), "report=photo", null)
          .toString();
    } catch (URISyntaxException e) {
      throw new IllegalArgumentException(e);
    }
  }

  static String place(String fid) {
    if (!fid.matches("[A-Za-z0-9_-]{1,128}"))
      throw new IllegalArgumentException("Invalid place identity");
    return "https://fotoshi.com/place/" + fid + "?report=place";
  }
}
