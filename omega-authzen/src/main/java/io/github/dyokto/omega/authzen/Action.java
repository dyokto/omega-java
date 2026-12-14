package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;
import java.util.Objects;

/**
 * The kind of access requested (AuthZEN 1.0 §5.3).
 *
 * @param name the action name, never null
 * @param properties additional attributes (§5.3.1), or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Action(String name, Map<String, Object> properties) {

  /** Checks that {@code name} is present and copies {@code properties}. */
  public Action {
    Objects.requireNonNull(name, "action name");
    properties = Json.copyOrNull(properties);
  }

  /**
   * An action with a name and no properties.
   *
   * @param name the action name
   * @return the action
   */
  public static Action of(String name) {
    return new Action(name, null);
  }
}
