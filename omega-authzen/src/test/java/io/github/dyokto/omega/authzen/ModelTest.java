package io.github.dyokto.omega.authzen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ModelTest {

  @Test
  void anEvaluationNeedsIdsOnSubjectAndResource() {
    Action read = Action.of("read");
    Resource orders = Resource.of("HttpPath", "/api/orders");
    assertThrows(
        NullPointerException.class,
        () -> EvaluationRequest.of(Subject.ofType("Spiffe"), read, orders));
    assertThrows(
        NullPointerException.class,
        () -> EvaluationRequest.of(Subject.spiffe("spiffe://td/a"), read, Resource.ofType("X")));
    assertThrows(NullPointerException.class, () -> Subject.of(null, "a"));
    assertThrows(NullPointerException.class, () -> Action.of(null));
  }

  @Test
  void propertiesKeepNullValuesAndAreCopied() throws Exception {
    Map<String, Object> properties = new HashMap<>();
    properties.put("department", null);
    Subject subject = Subject.spiffe("spiffe://td/a").withProperties(properties);
    properties.put("added", "later");

    assertEquals(1, subject.properties().size());
    assertNull(subject.properties().get("department"));
    assertEquals(
        "{\"type\":\"Spiffe\",\"id\":\"spiffe://td/a\",\"properties\":{\"department\":null}}",
        Json.MAPPER.writeValueAsString(subject));
    assertThrows(UnsupportedOperationException.class, () -> subject.properties().put("x", 1));
  }

  @Test
  void semanticsUseTheRegisteredNames() throws Exception {
    assertEquals(
        "\"permit_on_first_permit\"",
        Json.MAPPER.writeValueAsString(EvaluationsSemantic.PERMIT_ON_FIRST_PERMIT));
  }

  @Test
  void errorMessagesAreReadFromJsonOrText() {
    assertEquals("x", AuthZenClient.errorMessage("{\"error\":\"x\"}".getBytes()));
    assertEquals("plain", AuthZenClient.errorMessage(" plain ".getBytes()));
    assertNull(AuthZenClient.errorMessage(new byte[0]));
    assertEquals(1024, AuthZenClient.errorMessage("y".repeat(5000).getBytes()).length());
  }
}
