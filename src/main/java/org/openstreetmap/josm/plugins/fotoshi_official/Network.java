// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.io.*;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.zip.GZIPInputStream;

/** Finite requests, no automatic retry loop; bodies bounded before parsing. */
final class Network {
  private static final String USER_AGENT =
      "Fotoshi-JOSM/0.1 (+https://github.com/fotoshi-labs/fotoshi-josm)";
  private static final int GRANT_RESPONSE_LIMIT = 4096;
  private static final HttpClient GRANTS =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

  private Network() {}

  static final class HttpFailure extends IOException {
    private static final long serialVersionUID = 1L;
    final int status;

    HttpFailure(int status, String message) {
      super(message);
      this.status = status;
    }
  }

  static byte[] get(String url, String key, int maxBytes) throws IOException {
    return request(url, key, maxBytes, null);
  }

  static byte[] post(String url, byte[] body, int maxBytes) throws IOException {
    return request(url, null, maxBytes, body);
  }

  static byte[] postMediaGrant(String url, String origin, String session) throws IOException {
    var request =
        HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(8))
            .header("Origin", origin)
            .header("Cookie", "__Host-fotoshi-media=" + session)
            .header("User-Agent", USER_AGENT)
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();
    try {
      var response = GRANTS.send(request, HttpResponse.BodyHandlers.ofInputStream());
      try (var body = response.body()) {
        if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
        byte[] bytes = body.readNBytes(GRANT_RESPONSE_LIMIT + 1);
        if (bytes.length > GRANT_RESPONSE_LIMIT) throw new IOException("Grant response too large");
        return bytes;
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new InterruptedIOException("Grant request cancelled");
    }
  }

  private static byte[] request(String url, String key, int maxBytes, byte[] requestBody)
      throws IOException {
    HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
    connection.setConnectTimeout(5000);
    connection.setReadTimeout(requestBody == null ? 8000 : 30000);
    connection.setInstanceFollowRedirects(false);
    connection.setRequestProperty("User-Agent", USER_AGENT);
    if (key != null && !key.isBlank())
      connection.setRequestProperty("Authorization", "Bearer " + key);
    try {
      if (requestBody != null) {
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(requestBody.length);
        connection.setRequestProperty("Content-Type", "application/json");
        try (OutputStream output = connection.getOutputStream()) {
          output.write(requestBody);
        }
      }
      int status = connection.getResponseCode();
      if (status != 200) {
        String retry = connection.getHeaderField("Retry-After");
        throw new HttpFailure(
            status,
            "HTTP "
                + status
                + (retry != null && retry.matches("[0-9]{1,6}")
                    ? "; retry after " + retry + " seconds"
                    : ""));
      }
      try (InputStream raw = connection.getInputStream();
          PushbackInputStream peek = new PushbackInputStream(raw, 2)) {
        byte[] magic = peek.readNBytes(2);
        peek.unread(magic);
        InputStream body =
            magic.length == 2 && (magic[0] & 255) == 31 && (magic[1] & 255) == 139
                ? new GZIPInputStream(peek)
                : peek;
        long deadline = System.nanoTime() + 12_000_000_000L;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int read; (read = body.read(buffer)) != -1; ) {
          if (Thread.currentThread().isInterrupted() || System.nanoTime() > deadline)
            throw new InterruptedIOException("Request cancelled or deadline exceeded");
          if (bytes.size() + read > maxBytes)
            throw new IOException("Response exceeds safe size limit");
          bytes.write(buffer, 0, read);
        }
        return bytes.toByteArray();
      }
    } finally {
      connection.disconnect();
    }
  }
}
