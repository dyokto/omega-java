package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The body of a Search response (§8.3); {@code results} is required and holds no null entry. The
 * checks run while Jackson reads the body, so a failure surfaces as a malformed response.
 */
record SearchBody<T>(List<T> results, Page page, Map<String, Object> context) {

  SearchBody {
    Objects.requireNonNull(results, "results");
    results = List.copyOf(results);
  }

  @JsonCreator
  static <T> SearchBody<T> fromJson(
      @JsonProperty(value = "results", required = true) List<T> results,
      @JsonProperty("page") Page page,
      @JsonProperty("context") Map<String, Object> context) {
    return new SearchBody<>(results, page, context);
  }
}
