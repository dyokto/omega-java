package io.github.dyokto.omega.authzen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import org.junit.jupiter.api.Test;

class MetadataTest {

  @Test
  void theWellKnownStringGoesBetweenHostAndPath() {
    assertEquals(
        URI.create("https://pdp.example.com/.well-known/authzen-configuration"),
        AuthZenClient.metadataUri(URI.create("https://pdp.example.com")));
    assertEquals(
        URI.create("https://pdp.example.com/.well-known/authzen-configuration/tenant1"),
        AuthZenClient.metadataUri(URI.create("https://pdp.example.com/tenant1")));
  }

  @Test
  void metadataWithAMatchingIdentifierIsRead() throws Exception {
    try (FakePdp pdp = new FakePdp()) {
      String base = pdp.uri().toString();
      pdp.ok(
          "{\"policy_decision_point\":\""
              + base
              + "\",\"access_evaluation_endpoint\":\""
              + base
              + "/access/v1/evaluation\",\"unknown_parameter\":1}");

      PdpMetadata metadata = AuthZenClient.builder(pdp.uri()).build().metadata();

      assertEquals(base, metadata.policyDecisionPoint());
      assertEquals(URI.create(base + "/access/v1/evaluation"), metadata.accessEvaluationEndpoint());
      assertNull(metadata.searchActionEndpoint(), "absent means not served (§9.1.1)");
      assertEquals("GET", pdp.last().method());
      assertTrue(pdp.last().header("X-Request-ID") != null, "metadata sends a request id too");
      assertEquals("/.well-known/authzen-configuration", pdp.last().path());
    }
  }

  @Test
  void metadataNamingAnotherPdpIsRefused() throws Exception {
    try (FakePdp pdp = new FakePdp()) {
      pdp.ok(
          """
          {"policy_decision_point":"https://evil.example",
           "access_evaluation_endpoint":"https://evil.example/access/v1/evaluation"}\
          """);

      AuthZenException e =
          assertThrows(
              AuthZenException.class, () -> AuthZenClient.builder(pdp.uri()).build().metadata());

      assertTrue(e.getMessage().contains("§9.2.3"), e.getMessage());
    }
  }

  @Test
  void metadataAdvertisingPlainHttpOnANetworkHostIsRefused() throws Exception {
    try (FakePdp pdp = new FakePdp()) {
      String base = pdp.uri().toString();
      pdp.ok(
          "{\"policy_decision_point\":\""
              + base
              + "\",\"access_evaluation_endpoint\":\""
              + base
              + "/access/v1/evaluation\",\"search_action_endpoint\":\"http://pdp.example.com/a\"}");

      AuthZenException e =
          assertThrows(
              AuthZenException.class, () -> AuthZenClient.builder(pdp.uri()).build().metadata());

      assertTrue(e.getMessage().contains("http://pdp.example.com/a"), e.getMessage());
    }
  }

  @Test
  void endpointUrlsMustBeHttpsOrLoopbackHttp() {
    assertTrue(Endpoints.usable(URI.create("https://pdp.example.com/x")));
    assertTrue(Endpoints.usable(URI.create("http://127.0.0.1:8080/x")));
    assertTrue(Endpoints.usable(URI.create("http://localhost/x")));
    assertTrue(Endpoints.usable(URI.create("http://[::1]:8080/x")));
    assertFalse(Endpoints.usable(URI.create("http://pdp.example.com/x")));
    assertFalse(Endpoints.usable(URI.create("http://127.0.0.1.evil.example/x")));
    assertFalse(Endpoints.usable(URI.create("/access/v1/evaluation")));
    assertFalse(Endpoints.usable(URI.create("https:///x")));
    assertFalse(Endpoints.usable(URI.create("https://pdp.example.com/x#f")));
  }

  @Test
  void metadataWithoutTheEvaluationEndpointIsRefused() throws Exception {
    try (FakePdp pdp = new FakePdp()) {
      pdp.ok("{\"policy_decision_point\":\"" + pdp.uri() + "\"}");

      assertThrows(
          AuthZenException.class, () -> AuthZenClient.builder(pdp.uri()).build().metadata());
    }
  }
}
