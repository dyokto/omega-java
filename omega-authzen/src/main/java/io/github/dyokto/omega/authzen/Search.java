package io.github.dyokto.omega.authzen;

import java.util.List;

/** Checks shared by the three Search requests. */
final class Search {

  /** omega's cap on candidates per Search request ({@code MaxSearchCandidates}). */
  static final int MAX_CANDIDATES = 100;

  private Search() {}

  /**
   * Requires exactly one of a type-only pattern and a candidate list. omega answers 400 when both
   * or neither are sent, and to an empty candidate list.
   */
  static void requireOneSpace(
      Object pattern, List<?> candidates, String patternKey, String listKey) {
    if (pattern == null && candidates == null) {
      throw new IllegalArgumentException("set " + patternKey + " or " + listKey);
    }
    if (pattern != null && candidates != null) {
      throw new IllegalArgumentException("set " + patternKey + " or " + listKey + ", not both");
    }
    if (candidates != null) {
      requireCandidateCount(candidates.size(), listKey);
    }
  }

  static void requireCandidateCount(int count, String listKey) {
    if (count == 0) {
      throw new IllegalArgumentException(listKey + " must hold at least one candidate");
    }
    if (count > MAX_CANDIDATES) {
      throw new IllegalArgumentException(
          listKey + " holds " + count + " candidates; the limit is " + MAX_CANDIDATES);
    }
  }
}
