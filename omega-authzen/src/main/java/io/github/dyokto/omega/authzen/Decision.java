package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A decision (AuthZEN 1.0 §5.5): a required boolean and an optional context.
 *
 * <p>The context keys are the PDP's own (§5.5.1). omega puts the ids of the policies that
 * determined the decision under {@code reasons}, and the policies that failed to evaluate under
 * {@code errors}; {@link #reasons()} reads the first. §5.5 lets a PEP refuse an allow whose context
 * it does not understand.
 *
 * @param decision true to permit, false to deny
 * @param context the decision context, or an empty map when the PDP sent none
 */
public record Decision(boolean decision, Map<String, Object> context) {

  /** Copies {@code context}, treating a missing one as empty. */
  public Decision {
    context = context == null ? Map.of() : Json.copyOrNull(context);
  }

  /**
   * Reads a decision from JSON. {@code decision} is required (§5.5): a body without it, or with a
   * non-boolean value, is refused rather than read as a deny that hides a broken PDP.
   */
  @JsonCreator
  static Decision fromJson(
      @JsonProperty(value = "decision", required = true) Boolean decision,
      @JsonProperty("context") Map<String, Object> context) {
    Objects.requireNonNull(decision, "decision");
    return new Decision(decision, context);
  }

  /**
   * The policy ids omega lists in {@code context.reasons}, or an empty list when there are none or
   * the PDP uses another shape.
   *
   * @return the policy ids, in the order the PDP sent them
   */
  public List<String> reasons() {
    if (!(context.get("reasons") instanceof List<?> list)) {
      return List.of();
    }
    return list.stream().filter(String.class::isInstance).map(String.class::cast).toList();
  }
}
