package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/** A local HTTP server that answers with scripted responses and records what it received. */
final class FakePdp implements AutoCloseable {

  /**
   * One scripted answer. With {@code stallMillis} above zero the server sends the headers and the
   * first byte of the body, then waits that long before the rest.
   */
  record Answer(
      int status,
      String body,
      Map<String, String> headers,
      boolean echoRequestId,
      long stallMillis) {
    Answer(int status, String body, Map<String, String> headers, boolean echoRequestId) {
      this(status, body, headers, echoRequestId, 0);
    }
  }

  /** One received request. */
  record Received(String method, String path, Map<String, List<String>> headers, String body) {
    JsonNode json() throws IOException {
      return Json.MAPPER.readTree(body);
    }

    String header(String name) {
      for (var entry : headers.entrySet()) {
        if (entry.getKey().equalsIgnoreCase(name)) {
          return entry.getValue().get(0);
        }
      }
      return null;
    }
  }

  private final HttpServer server;
  private final Deque<Answer> answers = new ArrayDeque<>();
  private final List<Received> received = new ArrayList<>();

  FakePdp() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", this::handle);
    server.start();
  }

  URI uri() {
    return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
  }

  /** Queues a 200 JSON answer that echoes the request id. */
  FakePdp ok(String body) {
    return answer(new Answer(200, body, Map.of(), true));
  }

  synchronized FakePdp answer(Answer answer) {
    answers.add(answer);
    return this;
  }

  synchronized List<Received> received() {
    return List.copyOf(received);
  }

  synchronized Received last() {
    return received.get(received.size() - 1);
  }

  private void handle(HttpExchange exchange) throws IOException {
    String body;
    try (InputStream in = exchange.getRequestBody()) {
      body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    Answer answer;
    synchronized (this) {
      received.add(
          new Received(
              exchange.getRequestMethod(),
              exchange.getRequestURI().getRawPath(),
              Map.copyOf(exchange.getRequestHeaders()),
              body));
      answer = answers.poll();
    }
    if (answer == null) {
      answer = new Answer(500, "{\"error\":\"no scripted answer\"}", Map.of(), false);
    }
    String requestId = exchange.getRequestHeaders().getFirst("X-Request-ID");
    if (answer.echoRequestId() && requestId != null) {
      exchange.getResponseHeaders().add("X-Request-ID", requestId);
    }
    answer.headers().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(answer.status(), bytes.length == 0 ? -1 : bytes.length);
    try (OutputStream out = exchange.getResponseBody()) {
      if (answer.stallMillis() > 0) {
        out.write(bytes, 0, 1);
        out.flush();
        sleep(answer.stallMillis());
        out.write(bytes, 1, bytes.length - 1);
      } else {
        out.write(bytes);
      }
    } catch (IOException e) {
      // The client gave up on a stalled answer; nothing to do.
    }
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
