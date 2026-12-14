package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The {@code page} object of a Search request (AuthZEN 1.0 §8.2.1).
 *
 * <p>When {@code token} is set, every other field of the request must be identical to the request
 * that produced it (§8.2); omega answers 400 otherwise. omega treats {@code limit} as the number of
 * candidates to evaluate, clamped to 100, so a page can hold fewer results than the limit and still
 * not be the last.
 *
 * @param token the {@code next_token} of the previous response, or null on the first request
 * @param limit the maximum number of results, or null for the PDP's default
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PageRequest(String token, Integer limit) {

  /** Checks that {@code limit} is not negative. */
  public PageRequest {
    if (limit != null && limit < 0) {
      throw new IllegalArgumentException("page limit must not be negative: " + limit);
    }
  }

  /**
   * A first page of at most {@code limit} results.
   *
   * @param limit the limit
   * @return the page request
   */
  public static PageRequest ofLimit(int limit) {
    return new PageRequest(null, limit);
  }

  /**
   * The request for the page after the one {@code page} describes, with the same limit.
   *
   * @param page the page object of the previous response
   * @return the page request
   */
  public PageRequest next(Page page) {
    return new PageRequest(page.nextToken(), limit);
  }
}
