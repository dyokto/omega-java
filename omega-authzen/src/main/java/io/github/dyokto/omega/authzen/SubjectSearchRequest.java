package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A Subject Search request (AuthZEN 1.0 §8.4.1): which subjects may perform {@code action} on
 * {@code resource}.
 *
 * <p>The search space is named one of two ways. {@code subject} with only a type is the spec's
 * shape; omega accepts it when the server runs with {@code --authzen-search-entity-store} and then
 * searches the Cedar entity store. {@code subjects} is omega's extension, an explicit list of up to
 * 100 candidates, which works on every omega server. Exactly one of them is set.
 *
 * @param subject the type-only subject pattern, or null when {@code subjects} is set
 * @param subjects the candidate subjects (omega extension), or null when {@code subject} is set
 * @param action the action
 * @param resource the resource, with an id
 * @param context the context, or null
 * @param page the page request, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SubjectSearchRequest(
    Subject subject,
    List<Subject> subjects,
    Action action,
    Resource resource,
    Map<String, Object> context,
    PageRequest page) {

  /** Checks the request shape and copies the collections. */
  public SubjectSearchRequest {
    Search.requireOneSpace(subject, subjects, "subject", "subjects");
    Objects.requireNonNull(action, "action");
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(resource.id(), "resource id");
    subjects = Json.copyOrNull(subjects);
    context = Json.copyOrNull(context);
  }

  /**
   * Searches every subject of {@code type} (the spec's shape).
   *
   * @param type the subject type
   * @param action the action
   * @param resource the resource
   * @return the request
   */
  public static SubjectSearchRequest ofType(String type, Action action, Resource resource) {
    return new SubjectSearchRequest(Subject.ofType(type), null, action, resource, null, null);
  }

  /**
   * Searches an explicit list of candidates (omega extension).
   *
   * @param candidates the candidates, 1 to 100
   * @param action the action
   * @param resource the resource
   * @return the request
   */
  public static SubjectSearchRequest ofCandidates(
      List<Subject> candidates, Action action, Resource resource) {
    return new SubjectSearchRequest(null, candidates, action, resource, null, null);
  }

  /**
   * This request with {@code context} in place of its current one.
   *
   * @param context the context, or null
   * @return a new request
   */
  public SubjectSearchRequest withContext(Map<String, Object> context) {
    return new SubjectSearchRequest(subject, subjects, action, resource, context, page);
  }

  /**
   * This request with {@code page} in place of its current one.
   *
   * @param page the page request, or null
   * @return a new request
   */
  public SubjectSearchRequest withPage(PageRequest page) {
    return new SubjectSearchRequest(subject, subjects, action, resource, context, page);
  }
}
