package io.github.dyokto.omega.authzen;

import java.util.List;

/**
 * The answer to an Access Evaluations request (AuthZEN 1.0 §7.2): one decision per evaluated entry,
 * in request order.
 *
 * <p>Under {@link EvaluationsSemantic#DENY_ON_FIRST_DENY} or {@link
 * EvaluationsSemantic#PERMIT_ON_FIRST_PERMIT} omega stops at the deciding entry, so the list can be
 * shorter than the request and ends with that entry's decision.
 *
 * <p>The client checks the list against the semantic before returning it: under {@code execute_all}
 * it holds one decision per entry, and a shorter list ends with the decision that stopped the
 * batch, after decisions that did not.
 *
 * <p>There is no single boolean for the batch; {@link #allPermitted()} is the strict one.
 *
 * @param evaluations the decisions
 * @param requested the number of entries in the request
 * @param requestId the {@code X-Request-ID} the PDP returned (§10.1.3)
 */
public record EvaluationsResponse(List<Decision> evaluations, int requested, String requestId) {

  /** Copies {@code evaluations}. */
  public EvaluationsResponse {
    evaluations = List.copyOf(evaluations);
    if (evaluations.size() > requested) {
      throw new IllegalArgumentException("more decisions than requested entries");
    }
  }

  /**
   * Whether every entry of the request was evaluated and permitted. False when the PDP stopped
   * early, even under {@code permit_on_first_permit}, because the entries after the stop were never
   * decided.
   *
   * @return true only if there is one decision per entry and all of them are {@code true}
   */
  public boolean allPermitted() {
    if (evaluations.size() != requested) {
      return false;
    }
    return evaluations.stream().allMatch(Decision::decision);
  }
}
