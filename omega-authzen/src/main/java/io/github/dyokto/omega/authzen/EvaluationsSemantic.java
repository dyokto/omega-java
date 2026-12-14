package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonValue;

/** How a PDP runs the entries of an Access Evaluations request (AuthZEN 1.0 §7.1.2.1). */
public enum EvaluationsSemantic {
  /** Evaluate every entry and return every decision. The default. */
  EXECUTE_ALL("execute_all"),
  /** Stop at the first deny; the response ends with it. */
  DENY_ON_FIRST_DENY("deny_on_first_deny"),
  /** Stop at the first permit; the response ends with it. */
  PERMIT_ON_FIRST_PERMIT("permit_on_first_permit");

  private final String wireName;

  EvaluationsSemantic(String wireName) {
    this.wireName = wireName;
  }

  /**
   * The value sent as {@code options.evaluations_semantic}.
   *
   * @return the wire name
   */
  @JsonValue
  public String wireName() {
    return wireName;
  }
}
