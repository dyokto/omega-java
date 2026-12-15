package io.github.dyokto.omega.authzen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SearchTest {

  private static final Subject APP = Subject.spiffe("spiffe://omega.local/app");
  private static final Resource ORDERS = Resource.of("HttpPath", "/api/orders");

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
  void subjectSearchSendsATypeOnlySubject() throws Exception {
    pdp.ok(
        """
        {"results":[{"type":"Spiffe","id":"spiffe://omega.local/app"}],
         "page":{"next_token":"t1","count":1}}\
        """);

    SearchResponse<Subject> response =
        client.searchSubject(
            SubjectSearchRequest.ofType("Spiffe", Action.of("read"), ORDERS)
                .withPage(PageRequest.ofLimit(1)));

    assertEquals(List.of(APP), response.results());
    assertTrue(response.hasNextPage());
    assertEquals("t1", response.page().nextToken());
    JsonNode json = pdp.last().json();
    assertEquals("/access/v1/search/subject", pdp.last().path());
    assertEquals("Spiffe", json.at("/subject/type").asText());
    assertTrue(json.at("/subject/id").isMissingNode());
    assertTrue(json.at("/subjects").isMissingNode());
    assertEquals(1, json.at("/page/limit").asInt());
    assertTrue(json.at("/page/token").isMissingNode());
  }

  @Test
  void resourceSearchSendsTheCandidateList() throws Exception {
    pdp.ok(
        """
        {"results":[{"type":"HttpPath","id":"/api/orders"}],"page":{"next_token":""}}\
        """);

    SearchResponse<Resource> response =
        client.searchResource(
            ResourceSearchRequest.ofCandidates(
                APP, Action.of("read"), List.of(ORDERS, Resource.of("HttpPath", "/api/admin"))));

    assertEquals(List.of(ORDERS), response.results());
    assertFalse(response.hasNextPage());
    JsonNode json = pdp.last().json();
    assertEquals("/access/v1/search/resource", pdp.last().path());
    assertEquals(2, json.at("/resources").size());
    assertTrue(json.at("/resource").isMissingNode());
  }

  @Test
  void actionSearchInTheSpecShapeHasNoActionKey() throws Exception {
    pdp.ok("{\"results\":[{\"name\":\"read\"}]}");

    SearchResponse<Action> response = client.searchAction(ActionSearchRequest.of(APP, ORDERS));

    assertEquals(List.of(Action.of("read")), response.results());
    assertFalse(response.hasNextPage(), "no page object means the whole result set");
    JsonNode json = pdp.last().json();
    assertTrue(json.at("/action").isMissingNode());
    assertTrue(json.at("/actions").isMissingNode());
  }

  @Test
  void searchAllFollowsTokensThroughEmptyPages() throws Exception {
    pdp.ok("{\"results\":[],\"page\":{\"next_token\":\"t1\",\"count\":0}}")
        .ok("{\"results\":[{\"name\":\"read\"}],\"page\":{\"next_token\":\"t2\",\"count\":1}}")
        .ok("{\"results\":[{\"name\":\"list\"}],\"page\":{\"next_token\":\"\",\"count\":1}}");

    List<Action> all =
        client.searchActionAll(
            ActionSearchRequest.of(APP, ORDERS).withPage(PageRequest.ofLimit(1)));

    assertEquals(List.of(Action.of("read"), Action.of("list")), all);
    List<FakePdp.Received> sent = pdp.received();
    assertEquals(3, sent.size());
    assertTrue(sent.get(0).json().at("/page/token").isMissingNode());
    assertEquals("t1", sent.get(1).json().at("/page/token").asText());
    assertEquals("t2", sent.get(2).json().at("/page/token").asText());
    for (FakePdp.Received received : sent) {
      assertEquals(1, received.json().at("/page/limit").asInt(), "limit stays identical (§8.2)");
    }
  }

  @Test
  void searchAllStopsOnATokenCycle() {
    pdp.ok("{\"results\":[],\"page\":{\"next_token\":\"A\"}}")
        .ok("{\"results\":[],\"page\":{\"next_token\":\"B\"}}")
        .ok("{\"results\":[],\"page\":{\"next_token\":\"A\"}}");

    assertThrows(
        AuthZenException.class,
        () ->
            client.searchSubjectAll(
                SubjectSearchRequest.ofType("Spiffe", Action.of("read"), ORDERS)));
    assertEquals(3, pdp.received().size());
  }

  @Test
  void searchAllRefusesALimitOfZero() {
    ActionSearchRequest request =
        ActionSearchRequest.of(APP, ORDERS).withPage(PageRequest.ofLimit(0));

    assertThrows(IllegalArgumentException.class, () -> client.searchActionAll(request));
    assertTrue(pdp.received().isEmpty());
  }

  @Test
  void aNullResultIsAMalformedResponse() {
    pdp.ok("{\"results\":[null]}");

    assertThrows(
        AuthZenException.class, () -> client.searchAction(ActionSearchRequest.of(APP, ORDERS)));
  }

  @Test
  void aResultOfAnotherTypeIsRefused() {
    pdp.ok("{\"results\":[{\"type\":\"User\",\"id\":\"alice\"}]}");

    assertThrows(
        AuthZenException.class,
        () ->
            client.searchSubject(SubjectSearchRequest.ofType("Spiffe", Action.of("read"), ORDERS)));
  }

  @Test
  void aResultThatWasNotACandidateIsRefused() {
    pdp.ok("{\"results\":[{\"type\":\"HttpPath\",\"id\":\"/api/admin\"}]}")
        .ok("{\"results\":[{\"name\":\"delete\"}]}");

    assertThrows(
        AuthZenException.class,
        () ->
            client.searchResource(
                ResourceSearchRequest.ofCandidates(APP, Action.of("read"), List.of(ORDERS))));
    assertThrows(
        AuthZenException.class,
        () ->
            client.searchAction(
                ActionSearchRequest.ofCandidates(APP, ORDERS, List.of(Action.of("read")))));
  }

  @Test
  void searchAllStopsOnARepeatedToken() {
    pdp.ok("{\"results\":[],\"page\":{\"next_token\":\"same\"}}")
        .ok("{\"results\":[],\"page\":{\"next_token\":\"same\"}}");

    assertThrows(
        AuthZenException.class,
        () ->
            client.searchSubjectAll(
                SubjectSearchRequest.ofType("Spiffe", Action.of("read"), ORDERS)));
  }

  @Test
  void aResponseWithoutResultsIsRefused() {
    pdp.ok("{\"page\":{\"next_token\":\"\"}}");

    assertThrows(
        AuthZenException.class, () -> client.searchAction(ActionSearchRequest.of(APP, ORDERS)));
  }

  @Test
  void aPageWithoutNextTokenIsRefused() {
    pdp.ok("{\"results\":[],\"page\":{\"count\":0}}");

    assertThrows(
        AuthZenException.class, () -> client.searchAction(ActionSearchRequest.of(APP, ORDERS)));
  }

  @Test
  void theSearchSpaceIsNamedExactlyOnce() {
    Action read = Action.of("read");
    assertThrows(
        IllegalArgumentException.class,
        () -> new SubjectSearchRequest(null, null, read, ORDERS, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new SubjectSearchRequest(
                Subject.ofType("Spiffe"), List.of(APP), read, ORDERS, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> ResourceSearchRequest.ofCandidates(APP, read, List.of()));
    var tooMany = Collections.nCopies(101, read);
    assertThrows(
        IllegalArgumentException.class,
        () -> ActionSearchRequest.ofCandidates(APP, ORDERS, tooMany));
  }

  @Test
  void aNegativeLimitIsRefused() {
    assertThrows(IllegalArgumentException.class, () -> PageRequest.ofLimit(-1));
  }
}
