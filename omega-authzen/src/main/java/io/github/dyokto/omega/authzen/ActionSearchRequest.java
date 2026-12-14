package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An Action Search request (AuthZEN 1.0 §8.6.1): which actions {@code subject} may perform on
 * {@code resource}.
 *
 * <p>The spec's shape carries no action at all ({@code actions} null); omega accepts it with {@code
 * --authzen-search-entity-store} and searches every {@code Action} entity. {@code actions} is
 * omega's candidate-list extension.
 *
 * @param subject the subject, with an id
 * @param resource the resource, with an id
 * @param actions the candidate actions (omega extension), or null for the spec's shape
 * @param context the context, or null
 * @param page the page request, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ActionSearchRequest(
    Subject subject,
    Resource resource,
    List<Action> actions,
    Map<String, Object> context,
    PageRequest page) {

  /** Checks the request shape and copies the collections. */
  public ActionSearchRequest {
    Objects.requireNonNull(subject, "subject");
    Objects.requireNonNull(subject.id(), "subject id");
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(resource.id(), "resource id");
    if (actions != null) {
      Search.requireCandidateCount(actions.size(), "actions");
    }
    actions = Json.copyOrNull(actions);
    context = Json.copyOrNull(context);
  }

  /**
   * Searches every action the PDP knows (the spec's shape).
   *
   * @param subject the subject
   * @param resource the resource
   * @return the request
   */
  public static ActionSearchRequest of(Subject subject, Resource resource) {
    return new ActionSearchRequest(subject, resource, null, null, null);
  }

  /**
   * Searches an explicit list of candidates (omega extension).
   *
   * @param subject the subject
   * @param resource the resource
   * @param candidates the candidates, 1 to 100
   * @return the request
   */
  public static ActionSearchRequest ofCandidates(
      Subject subject, Resource resource, List<Action> candidates) {
    return new ActionSearchRequest(subject, resource, candidates, null, null);
  }

  /**
   * This request with {@code context} in place of its current one.
   *
   * @param context the context, or null
   * @return a new request
   */
  public ActionSearchRequest withContext(Map<String, Object> context) {
    return new ActionSearchRequest(subject, resource, actions, context, page);
  }

  /**
   * This request with {@code page} in place of its current one.
   *
   * @param page the page request, or null
   * @return a new request
   */
  public ActionSearchRequest withPage(PageRequest page) {
    return new ActionSearchRequest(subject, resource, actions, context, page);
  }
}
