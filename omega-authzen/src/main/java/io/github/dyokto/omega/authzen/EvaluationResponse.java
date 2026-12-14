package io.github.dyokto.omega.authzen;

import java.util.Objects;

/**
 * The answer to an Access Evaluation request (AuthZEN 1.0 §6.2).
 *
 * @param decision the decision
 * @param requestId the {@code X-Request-ID} the PDP returned (§10.1.3), or null if it sent none
 */
public record EvaluationResponse(Decision decision, String requestId) {

  /** Checks that {@code decision} is present. */
  public EvaluationResponse {
    Objects.requireNonNull(decision, "decision");
  }

  /**
   * Whether the request is permitted.
   *
   * @return true only for {@code "decision": true}
   */
  public boolean allowed() {
    return decision.decision();
  }
}
