package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Objects;

/**
 * The {@code page} object of a Search response (AuthZEN 1.0 §8.2.2).
 *
 * @param nextToken the token for the next page; the empty string on the last page
 * @param count the number of results in this response, or null
 * @param total the number of matching results, or null (omega never sends it)
 */
public record Page(String nextToken, Integer count, Integer total) {

  /** Checks that {@code nextToken} is present. */
  public Page {
    Objects.requireNonNull(nextToken, "next_token");
  }

  /** {@code next_token} is required in a page object (§8.2.2). */
  @JsonCreator
  static Page fromJson(
      @JsonProperty(value = "next_token", required = true) String nextToken,
      @JsonProperty("count") Integer count,
      @JsonProperty("total") Integer total) {
    return new Page(nextToken, count, total);
  }

  /**
   * Whether more results may follow: true when {@code next_token} is not empty.
   *
   * @return true when there is a next page
   */
  public boolean hasNext() {
    return !nextToken.isEmpty();
  }
}
