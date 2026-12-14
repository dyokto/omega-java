package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;
import java.util.Objects;

/**
 * An Access Evaluation request (AuthZEN 1.0 §6.1): one subject, one action, one resource and an
 * optional context.
 *
 * @param subject the subject, with an id
 * @param action the action
 * @param resource the resource, with an id
 * @param context free-form context (§5.4), or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EvaluationRequest(
    Subject subject, Action action, Resource resource, Map<String, Object> context) {

  /** Checks that the request is complete and copies {@code context}. */
  public EvaluationRequest {
    Objects.requireNonNull(subject, "subject");
    Objects.requireNonNull(action, "action");
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(subject.id(), "subject id");
    Objects.requireNonNull(resource.id(), "resource id");
    context = Json.copyOrNull(context);
  }

  /**
   * A request without context.
   *
   * @param subject the subject
   * @param action the action
   * @param resource the resource
   * @return the request
   */
  public static EvaluationRequest of(Subject subject, Action action, Resource resource) {
    return new EvaluationRequest(subject, action, resource, null);
  }

  /**
   * This request with {@code context} in place of its current one.
   *
   * @param context the new context, or null to drop it
   * @return a new request
   */
  public EvaluationRequest withContext(Map<String, Object> context) {
    return new EvaluationRequest(subject, action, resource, context);
  }
}
