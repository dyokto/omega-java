package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;
import java.util.Objects;

/**
 * The target of a request (AuthZEN 1.0 §5.2).
 *
 * <p>{@code type} and {@code id} are required in an evaluation. A Resource Search names only the
 * type (§8.5.1), so {@code id} may be null there; {@link #ofType(String)} builds that shape.
 *
 * @param type the resource type, never null
 * @param id the identifier, scoped to {@code type}; null only in a search pattern
 * @param properties additional attributes (§5.2.1), or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Resource(String type, String id, Map<String, Object> properties) {

  /** Checks that {@code type} is present and copies {@code properties}. */
  public Resource {
    Objects.requireNonNull(type, "resource type");
    properties = Json.copyOrNull(properties);
  }

  /**
   * A resource with a type and an id.
   *
   * @param type the resource type
   * @param id the identifier
   * @return the resource
   */
  public static Resource of(String type, String id) {
    return new Resource(type, Objects.requireNonNull(id, "resource id"), null);
  }

  /**
   * A type-only resource, the pattern shape of a Resource Search (§8.5.1).
   *
   * @param type the resource type to search for
   * @return the resource
   */
  public static Resource ofType(String type) {
    return new Resource(type, null, null);
  }

  /**
   * This resource with {@code properties} in place of its current ones.
   *
   * @param properties the new properties, or null to drop them
   * @return a new resource
   */
  public Resource withProperties(Map<String, Object> properties) {
    return new Resource(type, id, properties);
  }
}
