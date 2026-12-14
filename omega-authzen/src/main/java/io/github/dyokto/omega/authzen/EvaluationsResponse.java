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
 * @param evaluations the decisions
 * @param requestId the {@code X-Request-ID} the PDP returned (§10.1.3), or null if it sent none
 */
public record EvaluationsResponse(List<Decision> evaluations, String requestId) {

  /** Copies {@code evaluations}. */
  public EvaluationsResponse {
    evaluations = List.copyOf(evaluations);
  }
}
