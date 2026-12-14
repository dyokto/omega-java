package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Objects;

/** The body of an Access Evaluations response (§7.2); {@code evaluations} is required. */
record EvaluationsBody(List<Decision> evaluations) {

  EvaluationsBody {
    Objects.requireNonNull(evaluations, "evaluations");
    evaluations = List.copyOf(evaluations);
  }

  @JsonCreator
  static EvaluationsBody fromJson(
      @JsonProperty(value = "evaluations", required = true) List<Decision> evaluations) {
    return new EvaluationsBody(evaluations);
  }
}
