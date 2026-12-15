package io.github.dyokto.omega.authzen;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What a Search result may be (§8.3): an entity of the type searched for, with an id, and, when the
 * request named candidates, one of them.
 */
final class SearchResults {

  private SearchResults() {}

  static Predicate<Subject> subjects(SubjectSearchRequest request) {
    if (request.subjects() != null) {
      Set<String> keys = new HashSet<>();
      request.subjects().forEach(candidate -> keys.add(key(candidate.type(), candidate.id())));
      return result -> result.id() != null && keys.contains(key(result.type(), result.id()));
    }
    String type = request.subject().type();
    return result -> result.id() != null && result.type().equals(type);
  }

  static Predicate<Resource> resources(ResourceSearchRequest request) {
    if (request.resources() != null) {
      Set<String> keys = new HashSet<>();
      request.resources().forEach(candidate -> keys.add(key(candidate.type(), candidate.id())));
      return result -> result.id() != null && keys.contains(key(result.type(), result.id()));
    }
    String type = request.resource().type();
    return result -> result.id() != null && result.type().equals(type);
  }

  static Predicate<Action> actions(ActionSearchRequest request) {
    List<Action> candidates = request.actions();
    if (candidates == null) {
      return result -> true;
    }
    Set<String> names = new HashSet<>();
    candidates.forEach(candidate -> names.add(candidate.name()));
    return result -> names.contains(result.name());
  }

  /** Candidates are matched on type and id; properties are not part of an entity's identity. */
  private static String key(String type, String id) {
    return type.length() + ":" + type + id;
  }
}
