package io.github.dyokto.omega.authzen;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;

/** Checks the URLs in PDP metadata (§9.1.1, §10.1). */
final class Endpoints {

  private Endpoints() {}

  /** Returns the first URL in {@code metadata} that is not usable, or null if all are. */
  static String firstUnusable(PdpMetadata metadata) {
    URI pdp;
    try {
      pdp = new URI(metadata.policyDecisionPoint());
    } catch (URISyntaxException e) {
      return metadata.policyDecisionPoint();
    }
    if (!usable(pdp) || pdp.getRawQuery() != null) {
      return metadata.policyDecisionPoint();
    }
    URI[] endpoints = {
      metadata.accessEvaluationEndpoint(),
      metadata.accessEvaluationsEndpoint(),
      metadata.searchSubjectEndpoint(),
      metadata.searchResourceEndpoint(),
      metadata.searchActionEndpoint(),
    };
    return Arrays.stream(endpoints)
        .filter(endpoint -> endpoint != null && !usable(endpoint))
        .map(URI::toString)
        .findFirst()
        .orElse(null);
  }

  /**
   * Absolute {@code https} with a host and no fragment. Plain {@code http} is allowed only for a
   * loopback host, where there is no network to protect.
   */
  static boolean usable(URI uri) {
    if (!uri.isAbsolute() || uri.getHost() == null || uri.getRawFragment() != null) {
      return false;
    }
    String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
    if (scheme.equals("https")) {
      return true;
    }
    return scheme.equals("http") && loopback(uri.getHost());
  }

  private static boolean loopback(String host) {
    String lower = host.toLowerCase(Locale.ROOT);
    return lower.equals("localhost")
        || lower.equals("[::1]")
        || lower.matches("127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}");
  }
}
