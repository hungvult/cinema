package com.cinema.account;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A minimal browser: keeps cookies and sends the CSRF header. It ignores the Secure attribute so
 * tests can run the production cookie settings over plain HTTP.
 */
class Browser {

  static final JsonMapper JSON = JsonMapper.builder().build();

  final Map<String, String> cookies = new ConcurrentHashMap<>();
  private final String baseUrl;
  private final HttpClient http;

  /** Connects from the given loopback address, such as 127.0.0.2. */
  Browser(int port, String localAddress) {
    this.baseUrl = "http://127.0.0.1:" + port;
    this.http = HttpClient.newBuilder().localAddress(InetAddress.ofLiteral(localAddress)).build();
  }

  record Response(int status, String body, HttpResponse<String> raw) {

    JsonNode json() {
      return JSON.readTree(body);
    }

    String code() {
      return json().path("code").asString();
    }

    List<String> errorFields() {
      return json().path("errors").valueStream().map(e -> e.path("field").asString()).toList();
    }

    String setCookie(String name) {
      return raw.headers().allValues("Set-Cookie").stream()
          .filter(c -> c.startsWith(name + "="))
          .findFirst()
          .orElseThrow();
    }
  }

  Response get(String path) {
    return send(request(path).GET());
  }

  /** Posts JSON the way the web app does: fetches a CSRF token first when none is stored. */
  Response post(String path, Object body) {
    return postRaw(path, body == null ? "" : JSON.writeValueAsString(body));
  }

  Response postRaw(String path, String body) {
    if (!cookies.containsKey("XSRF-TOKEN")) {
      get("/api/auth/csrf");
    }
    return send(
        request(path)
            .header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN"))
            .POST(BodyPublishers.ofString(body)));
  }

  Response postWithoutCsrf(String path, Object body) {
    return send(request(path).POST(BodyPublishers.ofString(JSON.writeValueAsString(body))));
  }

  HttpRequest.Builder request(String path) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create(baseUrl + path))
            .header("Content-Type", "application/json");
    if (!cookies.isEmpty()) {
      builder.header(
          "Cookie",
          cookies.entrySet().stream()
              .map(e -> e.getKey() + "=" + e.getValue())
              .collect(Collectors.joining("; ")));
    }
    return builder;
  }

  Response send(HttpRequest.Builder builder) {
    try {
      HttpResponse<String> raw = http.send(builder.build(), BodyHandlers.ofString());
      raw.headers().allValues("Set-Cookie").forEach(this::store);
      return new Response(raw.statusCode(), raw.body(), raw);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private void store(String header) {
    String[] pair = header.split(";", 2)[0].split("=", 2);
    if (pair[1].isEmpty()) {
      cookies.remove(pair[0]);
    } else {
      cookies.put(pair[0], pair[1]);
    }
  }
}
