package io.github.dyokto.omega.authzen;

import java.util.List;
import java.util.Map;

/**
 * The answer to a Search request (AuthZEN 1.0 §8.3).
 *
 * @param <T> {@link Subject}, {@link Resource} or {@link Action}
 * @param results the matching entities on this page
 * @param page the page object, or null when the PDP sent the whole result set
 * @param context the response context, or an empty map
 * @param requestId the {@code X-Request-ID} the PDP returned (§10.1.3), or null if it sent none
 */
public record SearchResponse<T>(
    List<T> results, Page page, Map<String, Object> context, String requestId) {

  /** Copies the collections. */
  public SearchResponse {
    results = List.copyOf(results);
    context = context == null ? Map.of() : Json.copyOrNull(context);
  }

  /**
   * Whether another page may hold more results. omega pages over the candidates rather than the
   * matches, so an empty {@link #results()} does not mean the search is over; this does.
   *
   * @return true when {@code page.next_token} is present and not empty
   */
  public boolean hasNextPage() {
    return page != null && page.hasNext();
  }
}
