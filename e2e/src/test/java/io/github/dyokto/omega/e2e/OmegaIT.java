package io.github.dyokto.omega.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dyokto.omega.authzen.Action;
import io.github.dyokto.omega.authzen.ActionSearchRequest;
import io.github.dyokto.omega.authzen.AuthZenClient;
import io.github.dyokto.omega.authzen.AuthZenException;
import io.github.dyokto.omega.authzen.Evaluation;
import io.github.dyokto.omega.authzen.EvaluationRequest;
import io.github.dyokto.omega.authzen.EvaluationResponse;
import io.github.dyokto.omega.authzen.EvaluationsRequest;
import io.github.dyokto.omega.authzen.EvaluationsResponse;
import io.github.dyokto.omega.authzen.EvaluationsSemantic;
import io.github.dyokto.omega.authzen.PageRequest;
import io.github.dyokto.omega.authzen.Resource;
import io.github.dyokto.omega.authzen.ResourceSearchRequest;
import io.github.dyokto.omega.authzen.SearchResponse;
import io.github.dyokto.omega.authzen.Subject;
import io.github.dyokto.omega.authzen.SubjectSearchRequest;
import io.github.dyokto.omega.spiffe.WorkloadIdentity;
import io.spiffe.bundle.x509bundle.X509Bundle;
import io.spiffe.spiffeid.TrustDomain;
import io.spiffe.svid.x509svid.X509Svid;
import io.spiffe.workloadapi.X509Source;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Runs against the omega server and agent that scripts/e2e.sh starts with the policies in
 * e2e/policies: only spiffe://omega.local/java/app may read /api/orders.
 */
class OmegaIT {

  private static final String APP_ID = "spiffe://omega.local/java/app";
  private static final Resource ORDERS = Resource.of("HttpPath", "/api/orders");
  private static final Resource ADMIN = Resource.of("HttpPath", "/api/admin");
  private static final Action READ = Action.of("read");
  private static final Action WRITE = Action.of("write");

  private static X509Source source;
  private static AuthZenClient client;

  @BeforeAll
  static void connect() throws Exception {
    source =
        WorkloadIdentity.x509Source(
            Path.of(requireEnv("OMEGA_AGENT_SOCKET")), Duration.ofSeconds(30));
    client = AuthZenClient.builder(URI.create(requireEnv("OMEGA_URL"))).build();
  }

  @AfterAll
  static void close() throws IOException {
    if (source != null) {
      source.close();
    }
  }

  private static String requireEnv(String name) {
    String value = System.getenv(name);
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(name + " is not set; run scripts/e2e.sh");
    }
    return value;
  }

  @Test
  void theAgentIssuesTheMappedSvid() throws Exception {
    X509Svid svid = source.getX509Svid();

    assertEquals(APP_ID, svid.getSpiffeId().toString());
    X509Certificate leaf = svid.getLeaf();
    leaf.checkValidity(new Date());
    X509Bundle bundle = source.getBundleForTrustDomain(TrustDomain.parse("omega.local"));
    assertFalse(bundle.getX509Authorities().isEmpty());
  }

  @Test
  void theWorkloadMayReadOrdersAndTheIdIsEchoed() throws Exception {
    Subject self = WorkloadIdentity.subject(source);

    EvaluationResponse response =
        client.evaluation(EvaluationRequest.of(self, READ, ORDERS), "java-e2e-1");

    assertTrue(response.allowed());
    assertEquals(List.of("app-may-read-orders"), response.decision().reasons());
    assertEquals("java-e2e-1", response.requestId());
  }

  @Test
  void writesAndOtherSubjectsAreDenied() throws Exception {
    Subject self = WorkloadIdentity.subject(source);
    Subject other = Subject.spiffe("spiffe://omega.local/java/other");

    assertFalse(client.evaluation(EvaluationRequest.of(self, WRITE, ORDERS)).allowed());
    assertFalse(client.evaluation(EvaluationRequest.of(other, READ, ORDERS)).allowed());
  }

  @Test
  void aBatchStopsAtTheFirstDeny() throws Exception {
    EvaluationsRequest request =
        EvaluationsRequest.builder()
            .subject(WorkloadIdentity.subject(source))
            .action(READ)
            .add(Evaluation.ofResource(ORDERS))
            .add(Evaluation.ofResource(ADMIN))
            .add(Evaluation.ofResource(ORDERS))
            .semantic(EvaluationsSemantic.DENY_ON_FIRST_DENY)
            .build();

    EvaluationsResponse response = client.evaluations(request, "java-e2e-batch");

    assertEquals(2, response.evaluations().size());
    assertTrue(response.evaluations().get(0).decision());
    assertFalse(response.evaluations().get(1).decision());
    assertEquals("java-e2e-batch", response.requestId());
    assertFalse(response.allPermitted());
  }

  @Test
  void subjectSearchWalksTheEntityStoreOnePageAtATime() throws Exception {
    SubjectSearchRequest request =
        SubjectSearchRequest.ofType("Spiffe", READ, ORDERS).withPage(PageRequest.ofLimit(1));

    SearchResponse<Subject> first = client.searchSubject(request);
    List<Subject> all = client.searchSubjectAll(request);

    assertTrue(first.hasNextPage(), "two Spiffe entities at one per page");
    assertEquals(List.of(Subject.spiffe(APP_ID)), all);
  }

  @Test
  void resourceSearchFiltersTheCandidates() throws Exception {
    ResourceSearchRequest request =
        ResourceSearchRequest.ofCandidates(
            WorkloadIdentity.subject(source), READ, List.of(ADMIN, ORDERS));

    assertEquals(List.of(ORDERS), client.searchResourceAll(request));
  }

  @Test
  void actionSearchInTheSpecShapeFindsRead() throws Exception {
    ActionSearchRequest request = ActionSearchRequest.of(WorkloadIdentity.subject(source), ORDERS);

    assertEquals(List.of(READ), client.searchActionAll(request));
  }

  @Test
  void aMalformedRequestIsA400WithTheIdEchoed() {
    ResourceSearchRequest request =
        ResourceSearchRequest.ofType(WorkloadIdentity.subject(source), READ, "NoSuchType");

    AuthZenException e =
        assertThrows(AuthZenException.class, () -> client.searchResource(request, "java-e2e-400"));

    assertEquals(400, e.statusCode());
    assertTrue(e.error().isPresent());
    assertEquals("java-e2e-400", e.requestId().orElseThrow());
  }

  @Test
  void metadataForAnotherIdentifierIsRefused() {
    // scripts/e2e.sh starts omega with --issuer-url https://omega.test, so the document names a
    // PDP other than the URL this client fetched it from (AuthZEN 1.0 §9.2.3).
    AuthZenException e = assertThrows(AuthZenException.class, () -> client.metadata());

    assertTrue(e.getMessage().contains("https://omega.test"), e.getMessage());
  }
}
