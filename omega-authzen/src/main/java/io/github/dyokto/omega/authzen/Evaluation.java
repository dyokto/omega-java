package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * One entry of an Access Evaluations request (AuthZEN 1.0 §7.1). Every field is optional: a field
 * left null takes the request's top-level default (§7.1.1).
 *
 * @param subject the subject, or null to use the default
 * @param action the action, or null to use the default
 * @param resource the resource, or null to use the default
 * @param context the context, or null to use the default
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Evaluation(
    Subject subject, Action action, Resource resource, Map<String, Object> context) {

  /** Copies {@code context}. */
  public Evaluation {
    context = Json.copyOrNull(context);
  }

  /**
   * An entry that overrides only the resource.
   *
   * @param resource the resource
   * @return the entry
   */
  public static Evaluation ofResource(Resource resource) {
    return new Evaluation(null, null, resource, null);
  }

  /**
   * An entry that overrides only the action.
   *
   * @param action the action
   * @return the entry
   */
  public static Evaluation ofAction(Action action) {
    return new Evaluation(null, action, null, null);
  }

  /**
   * An entry that overrides only the subject.
   *
   * @param subject the subject
   * @return the entry
   */
  public static Evaluation ofSubject(Subject subject) {
    return new Evaluation(subject, null, null, null);
  }
}
