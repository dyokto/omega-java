package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;
import java.util.Objects;

/**
 * The principal a request is about (AuthZEN 1.0 §5.1).
 *
 * <p>{@code type} and {@code id} are required in an evaluation. A Subject Search names only the
 * type (§8.4.1), so {@code id} may be null there; {@link #ofType(String)} builds that shape.
 *
 * <p>omega's Cedar PDP uses the entity type {@value #SPIFFE_TYPE} for workloads, with the SPIFFE ID
 * as {@code id}.
 *
 * @param type the subject type, never null
 * @param id the identifier, scoped to {@code type}; null only in a search pattern
 * @param properties additional attributes (§5.1.1), or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Subject(String type, String id, Map<String, Object> properties) {

  /** The Cedar entity type omega gives SPIFFE identities. */
  public static final String SPIFFE_TYPE = "Spiffe";

  /** Checks that {@code type} is present and copies {@code properties}. */
  public Subject {
    Objects.requireNonNull(type, "subject type");
    properties = Json.copyOrNull(properties);
  }

  /**
   * A subject with a type and an id.
   *
   * @param type the subject type
   * @param id the identifier
   * @return the subject
   */
  public static Subject of(String type, String id) {
    return new Subject(type, Objects.requireNonNull(id, "subject id"), null);
  }

  /**
   * A type-only subject, the pattern shape of a Subject Search (§8.4.1).
   *
   * @param type the subject type to search for
   * @return the subject
   */
  public static Subject ofType(String type) {
    return new Subject(type, null, null);
  }

  /**
   * A workload subject as omega's Cedar PDP names it: type {@value #SPIFFE_TYPE}, the SPIFFE ID as
   * the id.
   *
   * @param spiffeId the SPIFFE ID, for example {@code spiffe://example.org/payments}
   * @return the subject
   */
  public static Subject spiffe(String spiffeId) {
    return of(SPIFFE_TYPE, spiffeId);
  }

  /**
   * This subject with {@code properties} in place of its current ones.
   *
   * @param properties the new properties, or null to drop them
   * @return a new subject
   */
  public Subject withProperties(Map<String, Object> properties) {
    return new Subject(type, id, properties);
  }
}
