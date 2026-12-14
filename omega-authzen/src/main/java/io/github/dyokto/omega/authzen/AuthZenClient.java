package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * A client for the OpenID AuthZEN Authorization API 1.0 as omega serves it under {@code
 * /access/v1/}.
 *
 * <p>Every call sends an {@code X-Request-ID} (§10.1.3): the one passed in, or a random UUID. The
 * id the PDP echoes is on the response, and on {@link AuthZenException} for an error.
 *
 * <p>A deny is a normal response with {@link EvaluationResponse#allowed()} false. Anything else
 * that goes wrong (a non-2xx status, a body that is not a valid AuthZEN response, a timeout, a
 * connection failure) is an {@link IOException}, so a PEP that denies on {@code IOException} fails
 * closed.
 *
 * <p>Instances are immutable and safe to share between threads.
 */
public final class AuthZenClient {

  /** Path of the Access Evaluation API (§6). */
  static final String EVALUATION_PATH = "/access/v1/evaluation";

  /** Path of the Access Evaluations API (§7). */
  static final String EVALUATIONS_PATH = "/access/v1/evaluations";

  /** Path of the Subject Search API (§8.4). */
  static final String SEARCH_SUBJECT_PATH = "/access/v1/search/subject";

  /** Path of the Resource Search API (§8.5). */
  static final String SEARCH_RESOURCE_PATH = "/access/v1/search/resource";

  /** Path of the Action Search API (§8.6). */
  static final String SEARCH_ACTION_PATH = "/access/v1/search/action";

  /** Well-known suffix for PDP metadata (§9.2). */
  static final String METADATA_PATH = "/.well-known/authzen-configuration";

  /** The request id header (§10.1.3). */
  static final String REQUEST_ID_HEADER = "X-Request-ID";

  /** Longest error message kept from a non-JSON error body. */
  private static final int ERROR_TEXT_LENGTH_MAX = 1024;

  /** Default bound on a response body. omega's largest answer is 100 search results. */
  public static final int RESPONSE_BYTES_MAX_DEFAULT = 1 << 20;

  /** Default per-request timeout. */
  public static final Duration TIMEOUT_DEFAULT = Duration.ofSeconds(10);

  /** Most pages the {@code *All} search methods will fetch before giving up. */
  public static final int SEARCH_PAGES_MAX = 1000;

  private final String pdp;
  private final URI base;
  private final HttpClient httpClient;
  private final Duration timeout;
  private final int responseBytesMax;
  private final Supplier<String> requestIds;
  private final Supplier<String> authorization;

  private AuthZenClient(Builder builder) {
    this.pdp = builder.pdp;
    this.base = URI.create(builder.pdp);
    this.httpClient = builder.httpClient != null ? builder.httpClient : HttpClient.newHttpClient();
    this.timeout = builder.timeout;
    this.responseBytesMax = builder.responseBytesMax;
    this.requestIds = builder.requestIds;
    this.authorization = builder.authorization;
  }

  /**
   * A builder for a client of the PDP at {@code pdp}, for example {@code http://127.0.0.1:8080} for
   * a local {@code omega server}. Endpoints are resolved under it, so {@code pdp} may carry a path
   * prefix. It must have no query or fragment (§9.1.1).
   *
   * @param pdp the PDP base URL
   * @return the builder
   */
  public static Builder builder(URI pdp) {
    return new Builder(pdp);
  }

  /**
   * Asks whether one subject may perform one action on one resource (§6).
   *
   * @param request the request
   * @return the decision
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public EvaluationResponse evaluation(EvaluationRequest request)
      throws IOException, InterruptedException {
    return evaluation(request, null);
  }

  /**
   * Asks whether one subject may perform one action on one resource (§6), with a given request id.
   *
   * @param request the request
   * @param requestId the {@code X-Request-ID} to send, or null for a random UUID
   * @return the decision
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public EvaluationResponse evaluation(EvaluationRequest request, String requestId)
      throws IOException, InterruptedException {
    Objects.requireNonNull(request, "request");
    Reply reply = post(EVALUATION_PATH, request, requestId);
    Decision decision = reply.read(Json.MAPPER.constructType(Decision.class));
    return new EvaluationResponse(decision, reply.requestId());
  }

  /**
   * Asks several questions in one call (§7).
   *
   * @param request the request
   * @return the decisions, in request order
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public EvaluationsResponse evaluations(EvaluationsRequest request)
      throws IOException, InterruptedException {
    return evaluations(request, null);
  }

  /**
   * Asks several questions in one call (§7), with a given request id.
   *
   * @param request the request
   * @param requestId the {@code X-Request-ID} to send, or null for a random UUID
   * @return the decisions, in request order
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public EvaluationsResponse evaluations(EvaluationsRequest request, String requestId)
      throws IOException, InterruptedException {
    Objects.requireNonNull(request, "request");
    Reply reply = post(EVALUATIONS_PATH, request, requestId);
    EvaluationsBody body = reply.read(Json.MAPPER.constructType(EvaluationsBody.class));
    if (body.evaluations().size() > request.evaluations().size()) {
      throw reply.malformed(
          "response holds "
              + body.evaluations().size()
              + " decisions for "
              + request.evaluations().size()
              + " evaluations",
          null);
    }
    return new EvaluationsResponse(body.evaluations(), reply.requestId());
  }

  /**
   * Finds the subjects that may perform an action on a resource (§8.4). Returns one page.
   *
   * @param request the request
   * @return the page
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public SearchResponse<Subject> searchSubject(SubjectSearchRequest request)
      throws IOException, InterruptedException {
    return searchSubject(request, null);
  }

  /**
   * Finds the subjects that may perform an action on a resource (§8.4), with a given request id.
   *
   * @param request the request
   * @param requestId the {@code X-Request-ID} to send, or null for a random UUID
   * @return the page
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public SearchResponse<Subject> searchSubject(SubjectSearchRequest request, String requestId)
      throws IOException, InterruptedException {
    Objects.requireNonNull(request, "request");
    return search(SEARCH_SUBJECT_PATH, request, requestId, Subject.class);
  }

  /**
   * Finds the resources a subject may perform an action on (§8.5). Returns one page.
   *
   * @param request the request
   * @return the page
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public SearchResponse<Resource> searchResource(ResourceSearchRequest request)
      throws IOException, InterruptedException {
    return searchResource(request, null);
  }

  /**
   * Finds the resources a subject may perform an action on (§8.5), with a given request id.
   *
   * @param request the request
   * @param requestId the {@code X-Request-ID} to send, or null for a random UUID
   * @return the page
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public SearchResponse<Resource> searchResource(ResourceSearchRequest request, String requestId)
      throws IOException, InterruptedException {
    Objects.requireNonNull(request, "request");
    return search(SEARCH_RESOURCE_PATH, request, requestId, Resource.class);
  }

  /**
   * Finds the actions a subject may perform on a resource (§8.6). Returns one page.
   *
   * @param request the request
   * @return the page
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public SearchResponse<Action> searchAction(ActionSearchRequest request)
      throws IOException, InterruptedException {
    return searchAction(request, null);
  }

  /**
   * Finds the actions a subject may perform on a resource (§8.6), with a given request id.
   *
   * @param request the request
   * @param requestId the {@code X-Request-ID} to send, or null for a random UUID
   * @return the page
   * @throws AuthZenException on an error status or a malformed response
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public SearchResponse<Action> searchAction(ActionSearchRequest request, String requestId)
      throws IOException, InterruptedException {
    Objects.requireNonNull(request, "request");
    return search(SEARCH_ACTION_PATH, request, requestId, Action.class);
  }

  /**
   * Walks every page of a Subject Search (§8.2) and returns all results. Each page gets its own
   * request id.
   *
   * @param request the first request; its page token, if any, is where the walk starts
   * @return the results of every page, in order
   * @throws AuthZenException on an error, or after {@value #SEARCH_PAGES_MAX} pages
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public List<Subject> searchSubjectAll(SubjectSearchRequest request)
      throws IOException, InterruptedException {
    return walkPages(request.page(), page -> searchSubject(request.withPage(page)));
  }

  /**
   * Walks every page of a Resource Search (§8.2) and returns all results.
   *
   * @param request the first request; its page token, if any, is where the walk starts
   * @return the results of every page, in order
   * @throws AuthZenException on an error, or after {@value #SEARCH_PAGES_MAX} pages
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public List<Resource> searchResourceAll(ResourceSearchRequest request)
      throws IOException, InterruptedException {
    return walkPages(request.page(), page -> searchResource(request.withPage(page)));
  }

  /**
   * Walks every page of an Action Search (§8.2) and returns all results.
   *
   * @param request the first request; its page token, if any, is where the walk starts
   * @return the results of every page, in order
   * @throws AuthZenException on an error, or after {@value #SEARCH_PAGES_MAX} pages
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public List<Action> searchActionAll(ActionSearchRequest request)
      throws IOException, InterruptedException {
    return walkPages(request.page(), page -> searchAction(request.withPage(page)));
  }

  /**
   * Fetches the PDP metadata (§9.2) and checks that its {@code policy_decision_point} is identical
   * to this client's PDP URL (§9.2.3). A mismatch is refused, since using the document would let
   * one PDP send this client to another's endpoints.
   *
   * @return the metadata
   * @throws AuthZenException on an error status, a malformed document or a mismatched identifier
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public PdpMetadata metadata() throws IOException, InterruptedException {
    URI uri = metadataUri(base);
    HttpRequest request = newRequest(uri, null).GET().build();
    Reply reply = send(request);
    PdpMetadata metadata = reply.read(Json.MAPPER.constructType(PdpMetadata.class));
    if (!metadata.policyDecisionPoint().equals(pdp)) {
      throw reply.malformed(
          "metadata names policy_decision_point "
              + metadata.policyDecisionPoint()
              + ", expected "
              + pdp
              + " (AuthZEN 1.0 §9.2.3)",
          null);
    }
    return metadata;
  }

  /** The metadata URL: the well-known string goes between the host and the path (§9.2). */
  static URI metadataUri(URI pdp) {
    String path = pdp.getRawPath() == null ? "" : pdp.getRawPath();
    return URI.create(pdp.getScheme() + "://" + pdp.getRawAuthority() + METADATA_PATH + path);
  }

  private <T> SearchResponse<T> search(
      String path, Object request, String requestId, Class<T> entity)
      throws IOException, InterruptedException {
    Reply reply = post(path, request, requestId);
    JavaType type = Json.MAPPER.getTypeFactory().constructParametricType(SearchBody.class, entity);
    SearchBody<T> body = reply.read(type);
    return new SearchResponse<>(body.results(), body.page(), body.context(), reply.requestId());
  }

  private <T> List<T> walkPages(PageRequest first, PageFetcher<T> fetcher)
      throws IOException, InterruptedException {
    List<T> results = new ArrayList<>();
    PageRequest page = first;
    for (int pages = 0; pages < SEARCH_PAGES_MAX; pages++) {
      SearchResponse<T> response = fetcher.fetch(page);
      results.addAll(response.results());
      if (!response.hasNextPage()) {
        return results;
      }
      PageRequest next =
          page == null
              ? new PageRequest(response.page().nextToken(), null)
              : page.next(response.page());
      if (page != null && next.token().equals(page.token())) {
        throw new AuthZenException(
            "PDP returned the same next_token twice", 200, null, response.requestId(), -1, null);
      }
      page = next;
    }
    throw new AuthZenException(
        "search did not finish within " + SEARCH_PAGES_MAX + " pages", 200, null, null, -1, null);
  }

  private Reply post(String path, Object body, String requestId)
      throws IOException, InterruptedException {
    byte[] json;
    try {
      json = Json.MAPPER.writeValueAsBytes(body);
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("request cannot be written as JSON", e);
    }
    String id = requestId != null ? requestId : requestIds.get();
    HttpRequest request =
        newRequest(endpoint(path), id)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(json))
            .build();
    return send(request);
  }

  private URI endpoint(String path) {
    String prefix = pdp.endsWith("/") ? pdp.substring(0, pdp.length() - 1) : pdp;
    return URI.create(prefix + path);
  }

  private HttpRequest.Builder newRequest(URI uri, String requestId) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(uri).timeout(timeout).header("Accept", "application/json");
    if (requestId != null) {
      builder.header(REQUEST_ID_HEADER, requestId);
    }
    if (authorization != null) {
      builder.header("Authorization", Objects.requireNonNull(authorization.get(), "authorization"));
    }
    return builder;
  }

  private Reply send(HttpRequest request) throws IOException, InterruptedException {
    HttpResponse<InputStream> response =
        httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
    String requestId = response.headers().firstValue(REQUEST_ID_HEADER).orElse(null);
    byte[] body;
    try (InputStream in = response.body()) {
      body = in.readNBytes(responseBytesMax + 1);
    }
    if (body.length > responseBytesMax) {
      throw new AuthZenException(
          "response body exceeds " + responseBytesMax + " bytes",
          response.statusCode(),
          null,
          requestId,
          -1,
          null);
    }
    int status = response.statusCode();
    if (status < 200 || status > 299) {
      String error = errorMessage(body);
      long retryAfter = retryAfterSeconds(response);
      throw new AuthZenException(
          "PDP answered " + status + (error == null ? "" : ": " + error),
          status,
          error,
          requestId,
          retryAfter,
          null);
    }
    return new Reply(status, body, requestId);
  }

  /** The error message of §10.1.2: omega's {@code {"error": "..."}}, or the body as text. */
  static String errorMessage(byte[] body) {
    if (body.length == 0) {
      return null;
    }
    try {
      JsonNode node = Json.MAPPER.readTree(body);
      if (node != null && node.path("error").isTextual()) {
        return node.path("error").asText();
      }
    } catch (IOException e) {
      // Not JSON: fall through to the text.
    }
    String text = new String(body, StandardCharsets.UTF_8).strip();
    if (text.isEmpty()) {
      return null;
    }
    if (text.length() > ERROR_TEXT_LENGTH_MAX) {
      return text.substring(0, ERROR_TEXT_LENGTH_MAX);
    }
    return text;
  }

  /** {@code Retry-After} as delay-seconds (RFC 9110 §10.2.3), or -1. An HTTP-date is ignored. */
  private static long retryAfterSeconds(HttpResponse<?> response) {
    String value = response.headers().firstValue("Retry-After").orElse("").strip();
    if (value.isEmpty() || value.length() > 9 || !value.chars().allMatch(Character::isDigit)) {
      return -1;
    }
    return Long.parseLong(value);
  }

  @FunctionalInterface
  private interface PageFetcher<T> {
    SearchResponse<T> fetch(PageRequest page) throws IOException, InterruptedException;
  }

  /** A 2xx response, read and bounded. */
  private record Reply(int status, byte[] body, String requestId) {

    <T> T read(JavaType type) throws AuthZenException {
      try {
        T value = Json.MAPPER.readValue(body, type);
        if (value == null) {
          throw malformed("response body is empty or null", null);
        }
        return value;
      } catch (IOException | IllegalArgumentException e) {
        if (e instanceof AuthZenException authZenException) {
          throw authZenException;
        }
        throw malformed("response is not a valid AuthZEN " + type.getRawClass().getSimpleName(), e);
      }
    }

    AuthZenException malformed(String message, Throwable cause) {
      return new AuthZenException(message, status, null, requestId, -1, cause);
    }
  }

  /** Builds an {@link AuthZenClient}. */
  public static final class Builder {
    private final String pdp;
    private HttpClient httpClient;
    private Duration timeout = TIMEOUT_DEFAULT;
    private int responseBytesMax = RESPONSE_BYTES_MAX_DEFAULT;
    private Supplier<String> requestIds = () -> UUID.randomUUID().toString();
    private Supplier<String> authorization;

    private Builder(URI pdp) {
      Objects.requireNonNull(pdp, "pdp");
      if (pdp.getScheme() == null || pdp.getRawAuthority() == null) {
        throw new IllegalArgumentException("pdp must be an absolute URL: " + pdp);
      }
      if (pdp.getRawQuery() != null || pdp.getRawFragment() != null) {
        throw new IllegalArgumentException("pdp must have no query or fragment: " + pdp);
      }
      String scheme = pdp.getScheme().toLowerCase(java.util.Locale.ROOT);
      if (!scheme.equals("https") && !scheme.equals("http")) {
        throw new IllegalArgumentException("pdp must be an http or https URL: " + pdp);
      }
      String text = pdp.toString();
      this.pdp = text.endsWith("/") ? text.substring(0, text.length() - 1) : text;
    }

    /**
     * The HTTP client to use, for example one with an {@code SSLContext} for mutual TLS. By default
     * a new {@link HttpClient} with default settings.
     *
     * @param httpClient the client
     * @return this builder
     */
    public Builder httpClient(HttpClient httpClient) {
      this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
      return this;
    }

    /**
     * The timeout of each request, from sending it to receiving the response headers.
     *
     * @param timeout the timeout, positive
     * @return this builder
     */
    public Builder timeout(Duration timeout) {
      Objects.requireNonNull(timeout, "timeout");
      if (timeout.isNegative() || timeout.isZero()) {
        throw new IllegalArgumentException("timeout must be positive: " + timeout);
      }
      this.timeout = timeout;
      return this;
    }

    /**
     * The largest response body accepted; a larger one is an {@link AuthZenException}.
     *
     * @param responseBytesMax the bound in bytes, positive
     * @return this builder
     */
    public Builder responseBytesMax(int responseBytesMax) {
      if (responseBytesMax <= 0 || responseBytesMax == Integer.MAX_VALUE) {
        throw new IllegalArgumentException("responseBytesMax out of range: " + responseBytesMax);
      }
      this.responseBytesMax = responseBytesMax;
      return this;
    }

    /**
     * Where request ids come from when a call does not pass one. Random UUIDs by default.
     *
     * @param requestIds the supplier
     * @return this builder
     */
    public Builder requestIds(Supplier<String> requestIds) {
      this.requestIds = Objects.requireNonNull(requestIds, "requestIds");
      return this;
    }

    /**
     * An {@code Authorization} header value to send with every request, for a PDP behind a gateway
     * that authenticates callers (§11.2). Called once per request, so a token can rotate.
     *
     * @param authorization the supplier of the header value, for example {@code "Bearer ..."}
     * @return this builder
     */
    public Builder authorization(Supplier<String> authorization) {
      this.authorization = Objects.requireNonNull(authorization, "authorization");
      return this;
    }

    /**
     * Builds the client.
     *
     * @return the client
     */
    public AuthZenClient build() {
      return new AuthZenClient(this);
    }
  }
}
