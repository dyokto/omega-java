package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A Resource Search request (AuthZEN 1.0 §8.5.1): which resources {@code subject} may perform
 * {@code action} on.
 *
 * <p>As in {@link SubjectSearchRequest}, exactly one of the type-only {@code resource} (the spec's
 * shape, needs {@code --authzen-search-entity-store} on omega) and the candidate list {@code
 * resources} (omega extension) is set.
 *
 * @param subject the subject, with an id
 * @param action the action
 * @param resource the type-only resource pattern, or null when {@code resources} is set
 * @param resources the candidate resources (omega extension), or null when {@code resource} is set
 * @param context the context, or null
 * @param page the page request, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ResourceSearchRequest(
    Subject subject,
    Action action,
    Resource resource,
    List<Resource> resources,
    Map<String, Object> context,
    PageRequest page) {

  /** Checks the request shape and copies the collections. */
  public ResourceSearchRequest {
    Objects.requireNonNull(subject, "subject");
    Objects.requireNonNull(subject.id(), "subject id");
    Objects.requireNonNull(action, "action");
    Search.requireOneSpace(resource, resources, "resource", "resources");
    resources = Json.copyOrNull(resources);
    context = Json.copyOrNull(context);
  }

  /**
   * Searches every resource of {@code type} (the spec's shape).
   *
   * @param subject the subject
   * @param action the action
   * @param type the resource type
   * @return the request
   */
  public static ResourceSearchRequest ofType(Subject subject, Action action, String type) {
    return new ResourceSearchRequest(subject, action, Resource.ofType(type), null, null, null);
  }

  /**
   * Searches an explicit list of candidates (omega extension).
   *
   * @param subject the subject
   * @param action the action
   * @param candidates the candidates, 1 to 100
   * @return the request
   */
  public static ResourceSearchRequest ofCandidates(
      Subject subject, Action action, List<Resource> candidates) {
    return new ResourceSearchRequest(subject, action, null, candidates, null, null);
  }

  /**
   * This request with {@code context} in place of its current one.
   *
   * @param context the context, or null
   * @return a new request
   */
  public ResourceSearchRequest withContext(Map<String, Object> context) {
    return new ResourceSearchRequest(subject, action, resource, resources, context, page);
  }

  /**
   * This request with {@code page} in place of its current one.
   *
   * @param page the page request, or null
   * @return a new request
   */
  public ResourceSearchRequest withPage(PageRequest page) {
    return new ResourceSearchRequest(subject, action, resource, resources, context, page);
  }
}
