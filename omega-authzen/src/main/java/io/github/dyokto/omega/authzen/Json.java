package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared JSON configuration and copying helpers. */
final class Json {

  /**
   * The mapper for every request and response. Unknown keys are ignored, because §9.2.2 and the
   * extension points in §5 let a PDP add keys a PEP does not know (omega sends a top-level {@code
   * reasons} beside {@code context}). Trailing tokens are rejected so that a body with two JSON
   * values is malformed rather than half read. Scalar coercion is off, so {@code "decision":
   * "true"} or {@code 1} is a malformed response rather than a permit. A duplicate key is an error
   * too: AuthZEN payloads are I-JSON (§11.5, RFC 7493 §2.3), and reading {@code
   * {"decision":false,"decision":true}} last-wins would turn a deny into a permit.
   */
  static final ObjectMapper MAPPER =
      JsonMapper.builder()
          .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
          .build();

  private Json() {}

  /**
   * An unmodifiable copy that keeps insertion order and null values. {@link Map#copyOf} is not used
   * because AuthZEN properties and context may hold JSON {@code null} (§5.1.1).
   */
  static Map<String, Object> copyOrNull(Map<String, Object> map) {
    if (map == null) {
      return null;
    }
    return Collections.unmodifiableMap(new LinkedHashMap<>(map));
  }

  static <T> List<T> copyOrNull(List<T> list) {
    if (list == null) {
      return null;
    }
    return List.copyOf(list);
  }
}
