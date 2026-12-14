package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.util.Objects;

/**
 * Policy Decision Point metadata (AuthZEN 1.0 §9.1.1). An absent endpoint means the PDP does not
 * serve that API.
 *
 * @param policyDecisionPoint the PDP identifier
 * @param accessEvaluationEndpoint the Access Evaluation endpoint
 * @param accessEvaluationsEndpoint the Access Evaluations endpoint, or null
 * @param searchSubjectEndpoint the Subject Search endpoint, or null
 * @param searchResourceEndpoint the Resource Search endpoint, or null
 * @param searchActionEndpoint the Action Search endpoint, or null
 */
public record PdpMetadata(
    String policyDecisionPoint,
    URI accessEvaluationEndpoint,
    URI accessEvaluationsEndpoint,
    URI searchSubjectEndpoint,
    URI searchResourceEndpoint,
    URI searchActionEndpoint) {

  /** Checks the two required parameters. */
  public PdpMetadata {
    Objects.requireNonNull(policyDecisionPoint, "policy_decision_point");
    Objects.requireNonNull(accessEvaluationEndpoint, "access_evaluation_endpoint");
  }

  /** Reads the registered parameter names (§9.1.1, §12.1.3); unknown ones are ignored (§9.2.2). */
  @JsonCreator
  static PdpMetadata fromJson(
      @JsonProperty(value = "policy_decision_point", required = true) String pdp,
      @JsonProperty(value = "access_evaluation_endpoint", required = true) URI evaluation,
      @JsonProperty("access_evaluations_endpoint") URI evaluations,
      @JsonProperty("search_subject_endpoint") URI subjectSearch,
      @JsonProperty("search_resource_endpoint") URI resourceSearch,
      @JsonProperty("search_action_endpoint") URI actionSearch) {
    return new PdpMetadata(
        pdp, evaluation, evaluations, subjectSearch, resourceSearch, actionSearch);
  }
}
