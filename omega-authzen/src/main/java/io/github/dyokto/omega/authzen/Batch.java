package io.github.dyokto.omega.authzen;

import java.util.List;

/** Checks an Access Evaluations response against the request's semantic (§7.1.2.1, §7.2). */
final class Batch {

  private Batch() {}

  /**
   * Returns what is wrong with {@code decisions} as an answer to {@code request}, or null.
   *
   * <p>Under {@code execute_all} (the default) there is one decision per entry. Under a
   * short-circuit semantic every decision before the last is one that does not stop the batch, and
   * a list shorter than the request ends with one that does. Anything else would let a PEP treat an
   * entry that was never evaluated as decided.
   */
  static String check(EvaluationsRequest request, List<Decision> decisions) {
    int requested = request.evaluations().size();
    int answered = decisions.size();
    if (answered == 0) {
      return "response holds no decisions for " + requested + " evaluations";
    }
    if (answered > requested) {
      return "response holds " + answered + " decisions for " + requested + " evaluations";
    }
    EvaluationsSemantic semantic =
        request.options() == null ? null : request.options().evaluationsSemantic();
    if (semantic == null || semantic == EvaluationsSemantic.EXECUTE_ALL) {
      if (answered != requested) {
        return "execute_all answered " + answered + " of " + requested + " evaluations";
      }
      return null;
    }
    boolean stopping = semantic == EvaluationsSemantic.PERMIT_ON_FIRST_PERMIT;
    for (int index = 0; index < answered - 1; index++) {
      if (decisions.get(index).decision() == stopping) {
        return semantic.wireName() + " went on after the stopping decision at entry " + index;
      }
    }
    if (answered < requested && decisions.get(answered - 1).decision() != stopping) {
      return semantic.wireName()
          + " stopped at entry "
          + (answered - 1)
          + ", whose decision does not stop the batch";
    }
    return null;
  }
}
