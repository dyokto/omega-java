package io.github.dyokto.omega.authzen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthZenClientTest {

  private static final EvaluationRequest READ_ORDERS =
      EvaluationRequest.of(
          Subject.spiffe("spiffe://omega.local/app"),
          Action.of("read"),
          Resource.of("HttpPath", "/api/orders"));

  private FakePdp pdp;
  private AuthZenClient client;

  @BeforeEach
  void start() throws IOException {
    pdp = new FakePdp();
    client = AuthZenClient.builder(pdp.uri()).build();
  }

  @AfterEach
  void stop() {
    pdp.close();
  }

  @Test
  void evaluationSendsTheSpecShapeAndReadsAPermit() throws Exception {
    pdp.ok(
        """
        {"decision":true,"context":{"reasons":["p1"]},"reasons":["p1"]}\
        """);

    EvaluationResponse response =
        client.evaluation(READ_ORDERS.withContext(Map.of("ip", "10.0.0.1")), "req-1");

    assertTrue(response.allowed());
    assertEquals(List.of("p1"), response.decision().reasons());
    assertEquals("req-1", response.requestId());
    FakePdp.Received sent = pdp.last();
    assertEquals("POST", sent.method());
    assertEquals("/access/v1/evaluation", sent.path());
    assertEquals("req-1", sent.header("X-Request-ID"));
    assertEquals("application/json", sent.header("Content-Type"));
    JsonNode json = sent.json();
    assertEquals("Spiffe", json.at("/subject/type").asText());
    assertEquals("spiffe://omega.local/app", json.at("/subject/id").asText());
    assertEquals("read", json.at("/action/name").asText());
    assertEquals("/api/orders", json.at("/resource/id").asText());
    assertEquals("10.0.0.1", json.at("/context/ip").asText());
    assertTrue(json.at("/subject/properties").isMissingNode(), "null fields are not sent");
  }

  @Test
  void evaluationReadsADenyWithoutContext() throws Exception {
    pdp.ok("{\"decision\":false}");

    EvaluationResponse response = client.evaluation(READ_ORDERS);

    assertFalse(response.allowed());
    assertEquals(Map.of(), response.decision().context());
    assertEquals(List.of(), response.decision().reasons());
  }

  @Test
  void aRequestIdIsGeneratedWhenNoneIsGiven() throws Exception {
    pdp.ok("{\"decision\":false}");

    EvaluationResponse response = client.evaluation(READ_ORDERS);

    String sent = pdp.last().header("X-Request-ID");
    assertEquals(sent, UUID.fromString(sent).toString());
    assertEquals(sent, response.requestId());
  }

  @Test
  void aPermitWithoutTheEchoedIdIsRefused() {
    pdp.answer(new FakePdp.Answer(200, "{\"decision\":true}", Map.of(), false));

    AuthZenException e = assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS));

    assertTrue(e.getMessage().contains("§10.1.3"), e.getMessage());
  }

  @Test
  void aPermitEchoingAnotherIdIsRefused() {
    pdp.answer(
        new FakePdp.Answer(200, "{\"decision\":true}", Map.of("X-Request-ID", "other"), false));

    assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS, "mine"));
  }

  @Test
  void aDuplicateDecisionKeyIsRefused() {
    pdp.ok("{\"decision\":false,\"decision\":true}");

    assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS));
  }

  @Test
  void deeplyNestedContextIsAMalformedResponse() {
    String nested = "{\"a\":".repeat(5000) + "1" + "}".repeat(5000);
    pdp.ok("{\"decision\":true,\"context\":" + nested + "}");

    assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS));
  }

  @Test
  void aBodyThatStallsIsATimeout() {
    AuthZenClient quick = AuthZenClient.builder(pdp.uri()).timeout(Duration.ofMillis(500)).build();
    pdp.answer(new FakePdp.Answer(200, "{\"decision\":true}", Map.of(), true, 5000));

    assertTimeoutPreemptively(
        Duration.ofSeconds(3),
        () -> assertThrows(HttpTimeoutException.class, () -> quick.evaluation(READ_ORDERS)));
  }

  @Test
  void nullFromASupplierIsAnIoException() {
    AuthZenClient noToken = AuthZenClient.builder(pdp.uri()).authorization(() -> null).build();
    AuthZenClient noId = AuthZenClient.builder(pdp.uri()).requestIds(() -> null).build();

    assertThrows(IOException.class, () -> noToken.evaluation(READ_ORDERS));
    assertThrows(IOException.class, () -> noId.evaluation(READ_ORDERS));
    assertTrue(pdp.received().isEmpty(), "nothing is sent");
  }

  @Test
  void aBodyWithoutDecisionIsRefusedNotReadAsDeny() {
    pdp.ok("{\"context\":{}}");

    AuthZenException e = assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS));

    assertEquals(200, e.statusCode());
  }

  @Test
  void aDecisionThatIsNotABooleanIsRefused() {
    for (String body :
        List.of("{\"decision\":\"true\"}", "{\"decision\":1}", "{\"decision\":null}")) {
      pdp.ok(body);
      assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS), body);
    }
  }

  @Test
  void aBodyThatIsNotJsonIsRefused() {
    for (String body : List.of("", "null", "[]", "<html>", "{\"decision\":true} {}")) {
      pdp.ok(body);
      assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS), body);
    }
  }

  @Test
  void anErrorStatusCarriesTheMessageAndTheEchoedId() {
    pdp.answer(
        new FakePdp.Answer(
            400, "{\"error\":\"subject.type and subject.id are required\"}", Map.of(), true));

    AuthZenException e =
        assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS, "bad-1"));

    assertEquals(400, e.statusCode());
    assertEquals("subject.type and subject.id are required", e.error().orElseThrow());
    assertEquals("bad-1", e.requestId().orElseThrow());
    assertTrue(e.retryAfter().isEmpty());
  }

  @Test
  void aNotLeaderAnswerCarriesRetryAfter() {
    pdp.answer(
        new FakePdp.Answer(503, "{\"error\":\"not leader\"}", Map.of("Retry-After", "1"), true));

    AuthZenException e = assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS));

    assertEquals(503, e.statusCode());
    assertEquals(Duration.ofSeconds(1), e.retryAfter().orElseThrow());
  }

  @Test
  void aPlainTextErrorBodyIsKeptAsText() {
    pdp.answer(new FakePdp.Answer(401, "missing bearer token\n", Map.of(), false));

    AuthZenException e = assertThrows(AuthZenException.class, () -> client.evaluation(READ_ORDERS));

    assertEquals("missing bearer token", e.error().orElseThrow());
  }

  @Test
  void anOversizedBodyIsRefused() throws IOException {
    AuthZenClient small = AuthZenClient.builder(pdp.uri()).responseBytesMax(32).build();
    pdp.ok("{\"decision\":true,\"context\":{\"padding\":\"" + "x".repeat(64) + "\"}}");

    assertThrows(AuthZenException.class, () -> small.evaluation(READ_ORDERS));
  }

  @Test
  void theAuthorizationSupplierIsCalledPerRequest() throws Exception {
    int[] calls = {0};
    AuthZenClient authed =
        AuthZenClient.builder(pdp.uri()).authorization(() -> "Bearer t" + ++calls[0]).build();
    pdp.ok("{\"decision\":true}").ok("{\"decision\":true}");

    authed.evaluation(READ_ORDERS);
    authed.evaluation(READ_ORDERS);

    assertEquals("Bearer t1", pdp.received().get(0).header("Authorization"));
    assertEquals("Bearer t2", pdp.received().get(1).header("Authorization"));
  }

  @Test
  void endpointsKeepAPathPrefix() throws Exception {
    AuthZenClient prefixed = AuthZenClient.builder(URI.create(pdp.uri() + "/tenant1/")).build();
    pdp.ok("{\"decision\":true}");

    prefixed.evaluation(READ_ORDERS);

    assertEquals("/tenant1/access/v1/evaluation", pdp.last().path());
  }

  @Test
  void theBuilderRefusesUnusablePdpUrls() {
    for (String url : List.of("pdp.example.com", "ftp://pdp", "https://pdp?x=1", "https://pdp#f")) {
      assertThrows(
          IllegalArgumentException.class, () -> AuthZenClient.builder(URI.create(url)), url);
    }
  }
}
