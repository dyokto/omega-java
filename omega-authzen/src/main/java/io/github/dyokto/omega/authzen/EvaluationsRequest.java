package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An Access Evaluations request (AuthZEN 1.0 §7.1): top-level defaults and a list of entries.
 *
 * <p>Each entry inherits the top-level subject, action, resource and context it does not set
 * (§7.1.1). omega answers 400 when an entry is still missing a subject, action or resource after
 * that merge, and caps a request at {@value #MAX_EVALUATIONS} entries.
 *
 * @param subject the default subject, or null
 * @param action the default action, or null
 * @param resource the default resource, or null
 * @param context the default context, or null
 * @param evaluations the entries, at least one
 * @param options execution options (§7.1.2), or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EvaluationsRequest(
    Subject subject,
    Action action,
    Resource resource,
    Map<String, Object> context,
    List<Evaluation> evaluations,
    Options options) {

  /** omega's cap on entries per request ({@code MaxBatchEvaluations}). */
  public static final int MAX_EVALUATIONS = 100;

  /** Checks the entry count and copies the collections. */
  public EvaluationsRequest {
    Objects.requireNonNull(evaluations, "evaluations");
    if (evaluations.isEmpty()) {
      throw new IllegalArgumentException("evaluations must hold at least one entry");
    }
    if (evaluations.size() > MAX_EVALUATIONS) {
      throw new IllegalArgumentException(
          "evaluations holds " + evaluations.size() + " entries; the limit is " + MAX_EVALUATIONS);
    }
    context = Json.copyOrNull(context);
    evaluations = List.copyOf(evaluations);
  }

  /**
   * A builder with no defaults and no entries.
   *
   * @return the builder
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * The {@code options} object (§7.1.2).
   *
   * @param evaluationsSemantic the semantic, or null for the PDP's default ({@code execute_all})
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Options(
      @JsonProperty("evaluations_semantic") EvaluationsSemantic evaluationsSemantic) {}

  /** Builds an {@link EvaluationsRequest}. */
  public static final class Builder {
    private Subject subject;
    private Action action;
    private Resource resource;
    private Map<String, Object> context;
    private final List<Evaluation> evaluations = new ArrayList<>();
    private EvaluationsSemantic semantic;

    private Builder() {}

    /**
     * Sets the default subject.
     *
     * @param subject the subject
     * @return this builder
     */
    public Builder subject(Subject subject) {
      this.subject = subject;
      return this;
    }

    /**
     * Sets the default action.
     *
     * @param action the action
     * @return this builder
     */
    public Builder action(Action action) {
      this.action = action;
      return this;
    }

    /**
     * Sets the default resource.
     *
     * @param resource the resource
     * @return this builder
     */
    public Builder resource(Resource resource) {
      this.resource = resource;
      return this;
    }

    /**
     * Sets the default context.
     *
     * @param context the context
     * @return this builder
     */
    public Builder context(Map<String, Object> context) {
      this.context = context;
      return this;
    }

    /**
     * Appends an entry.
     *
     * @param evaluation the entry
     * @return this builder
     */
    public Builder add(Evaluation evaluation) {
      evaluations.add(Objects.requireNonNull(evaluation, "evaluation"));
      return this;
    }

    /**
     * Sets {@code options.evaluations_semantic}.
     *
     * @param semantic the semantic
     * @return this builder
     */
    public Builder semantic(EvaluationsSemantic semantic) {
      this.semantic = semantic;
      return this;
    }

    /**
     * Builds the request.
     *
     * @return the request
     */
    public EvaluationsRequest build() {
      Options options = semantic == null ? null : new Options(semantic);
      return new EvaluationsRequest(subject, action, resource, context, evaluations, options);
    }
  }
}
