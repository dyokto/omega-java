package io.github.dyokto.omega.authzen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EvaluationsTest {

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

  private static EvaluationsRequest twoResources(EvaluationsSemantic semantic) {
    return EvaluationsRequest.builder()
        .subject(Subject.spiffe("spiffe://omega.local/app"))
        .action(Action.of("read"))
        .add(Evaluation.ofResource(Resource.of("HttpPath", "/a")))
        .add(Evaluation.ofResource(Resource.of("HttpPath", "/b")))
        .semantic(semantic)
        .build();
  }

  @Test
  void defaultsAndOptionsAreSentAsInSection7() throws Exception {
    pdp.ok("{\"evaluations\":[{\"decision\":true},{\"decision\":false}]}");

    EvaluationsResponse response =
        client.evaluations(twoResources(EvaluationsSemantic.DENY_ON_FIRST_DENY), "batch-1");

    assertEquals(2, response.evaluations().size());
    assertTrue(response.evaluations().get(0).decision());
    assertFalse(response.evaluations().get(1).decision());
    assertEquals("batch-1", response.requestId());
    JsonNode json = pdp.last().json();
    assertEquals("/access/v1/evaluations", pdp.last().path());
    assertEquals("spiffe://omega.local/app", json.at("/subject/id").asText());
    assertEquals("read", json.at("/action/name").asText());
    assertTrue(json.at("/resource").isMissingNode());
    assertEquals("/b", json.at("/evaluations/1/resource/id").asText());
    assertTrue(json.at("/evaluations/0/subject").isMissingNode());
    assertEquals("deny_on_first_deny", json.at("/options/evaluations_semantic").asText());
  }

  @Test
  void optionsAreOmittedWithoutASemantic() throws Exception {
    pdp.ok("{\"evaluations\":[{\"decision\":true},{\"decision\":true}]}");

    client.evaluations(twoResources(null));

    assertTrue(pdp.last().json().at("/options").isMissingNode());
  }

  @Test
  void aShortCircuitedResponseIsAccepted() throws Exception {
    pdp.ok("{\"evaluations\":[{\"decision\":false}]}")
        .ok("{\"evaluations\":[{\"decision\":true}]}");

    EvaluationsResponse denied =
        client.evaluations(twoResources(EvaluationsSemantic.DENY_ON_FIRST_DENY));
    EvaluationsResponse permitted =
        client.evaluations(twoResources(EvaluationsSemantic.PERMIT_ON_FIRST_PERMIT));

    assertEquals(1, denied.evaluations().size());
    assertFalse(denied.allPermitted());
    assertEquals(1, permitted.evaluations().size());
    assertFalse(permitted.allPermitted(), "the second entry was never evaluated");
  }

  @Test
  void allPermittedNeedsEveryEntryPermitted() throws Exception {
    pdp.ok("{\"evaluations\":[{\"decision\":true},{\"decision\":true}]}")
        .ok("{\"evaluations\":[{\"decision\":true},{\"decision\":false}]}");

    assertTrue(client.evaluations(twoResources(null)).allPermitted());
    assertFalse(client.evaluations(twoResources(null)).allPermitted());
  }

  @Test
  void executeAllMustAnswerEveryEntry() {
    for (EvaluationsSemantic semantic :
        new EvaluationsSemantic[] {null, EvaluationsSemantic.EXECUTE_ALL}) {
      pdp.ok("{\"evaluations\":[{\"decision\":true}]}");
      assertThrows(AuthZenException.class, () -> client.evaluations(twoResources(semantic)));
    }
  }

  @Test
  void aShortCircuitMustStopOnTheStoppingDecision() {
    // deny_on_first_deny that stops on a permit: the second entry was never decided.
    pdp.ok("{\"evaluations\":[{\"decision\":true}]}");
    assertThrows(
        AuthZenException.class,
        () -> client.evaluations(twoResources(EvaluationsSemantic.DENY_ON_FIRST_DENY)));
    // permit_on_first_permit that stops on a deny.
    pdp.ok("{\"evaluations\":[{\"decision\":false}]}");
    assertThrows(
        AuthZenException.class,
        () -> client.evaluations(twoResources(EvaluationsSemantic.PERMIT_ON_FIRST_PERMIT)));
  }

  @Test
  void aShortCircuitMustNotGoOnAfterTheStoppingDecision() {
    pdp.ok("{\"evaluations\":[{\"decision\":false},{\"decision\":true}]}");

    assertThrows(
        AuthZenException.class,
        () -> client.evaluations(twoResources(EvaluationsSemantic.DENY_ON_FIRST_DENY)));
  }

  @Test
  void anEmptyListOfDecisionsIsRefused() {
    pdp.ok("{\"evaluations\":[]}");

    assertThrows(AuthZenException.class, () -> client.evaluations(twoResources(null)));
  }

  @Test
  void aNullDecisionIsRefused() {
    pdp.ok("{\"evaluations\":[{\"decision\":true},null]}");

    assertThrows(AuthZenException.class, () -> client.evaluations(twoResources(null)));
  }

  @Test
  void moreDecisionsThanEntriesIsRefused() {
    pdp.ok("{\"evaluations\":[{\"decision\":true},{\"decision\":true},{\"decision\":true}]}");

    assertThrows(AuthZenException.class, () -> client.evaluations(twoResources(null)));
  }

  @Test
  void aResponseWithoutEvaluationsIsRefused() {
    pdp.ok("{\"decision\":true}");

    assertThrows(AuthZenException.class, () -> client.evaluations(twoResources(null)));
  }

  @Test
  void anEntryWithoutDecisionIsRefused() {
    pdp.ok("{\"evaluations\":[{\"decision\":true},{\"context\":{}}]}");

    assertThrows(AuthZenException.class, () -> client.evaluations(twoResources(null)));
  }

  @Test
  void theEntryCountIsBounded() {
    assertThrows(
        IllegalArgumentException.class, () -> EvaluationsRequest.builder().build(), "empty");
    var tooMany =
        Collections.nCopies(
            EvaluationsRequest.MAX_EVALUATIONS + 1,
            Evaluation.ofResource(Resource.of("HttpPath", "/a")));
    assertThrows(
        IllegalArgumentException.class,
        () -> new EvaluationsRequest(null, null, null, null, tooMany, null));
  }
}
