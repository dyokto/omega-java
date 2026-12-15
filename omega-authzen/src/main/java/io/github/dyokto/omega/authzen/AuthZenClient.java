package io.github.dyokto.omega.authzen;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A client for the OpenID AuthZEN Authorization API 1.0 as omega serves it under {@code
 * /access/v1/}.
 *
 * <p>Every call sends an {@code X-Request-ID} (§10.1.3): the one passed in, or one from {@link
 * Builder#requestIds}, random UUIDs by default. A 2xx answer from an {@code /access/v1/} endpoint
 * must echo the same id, since §10.1.3 makes that a MUST for the PDP; one that does not is a
 * malformed response. omega does not echo the id on its metadata document, so {@link #metadata()}
 * sends one without requiring it back. The id echoed with an error is on {@link AuthZenException}.
 *
 * <p>A deny is a normal response with {@link EvaluationResponse#allowed()} false. Anything else
 * that goes wrong (a non-2xx status, a body that is not a valid AuthZEN response, no complete
 * response within the timeout, a connection failure, a request id or authorization supplier that
 * returns null) is an {@link IOException}, so a PEP that denies on {@code IOException} fails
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
    String problem = Batch.check(request, body.evaluations());
    if (problem != null) {
      throw reply.malformed(problem, null);
    }
    return new EvaluationsResponse(
        body.evaluations(), request.evaluations().size(), reply.requestId());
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
    return search(
        SEARCH_SUBJECT_PATH, request, requestId, Subject.class, SearchResults.subjects(request));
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
    return search(
        SEARCH_RESOURCE_PATH, request, requestId, Resource.class, SearchResults.resources(request));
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
    return search(
        SEARCH_ACTION_PATH, request, requestId, Action.class, SearchResults.actions(request));
  }

  /**
   * Walks every page of a Subject Search (§8.2) and returns all results. Each page gets its own
   * request id.
   *
   * @param request the first request; its page token, if any, is where the walk starts
   * @return the results of every page, in order
   * @throws IllegalArgumentException if the request asks for pages of 0 results, which never end
   * @throws AuthZenException on an error, on a {@code next_token} seen before, or after {@value
   *     #SEARCH_PAGES_MAX} pages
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
   * @throws IllegalArgumentException if the request asks for pages of 0 results, which never end
   * @throws AuthZenException on an error, on a {@code next_token} seen before, or after {@value
   *     #SEARCH_PAGES_MAX} pages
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
   * @throws IllegalArgumentException if the request asks for pages of 0 results, which never end
   * @throws AuthZenException on an error, on a {@code next_token} seen before, or after {@value
   *     #SEARCH_PAGES_MAX} pages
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
   * one PDP send this client to another's endpoints. Every URL in the document must be absolute
   * {@code https} with a host (§9.1.1, §10.1); plain {@code http} is accepted only for a loopback
   * host, for a PDP on the same machine.
   *
   * @return the metadata
   * @throws AuthZenException on an error status, a malformed document or a mismatched identifier
   * @throws IOException on a transport failure
   * @throws InterruptedException if interrupted while waiting
   */
  public PdpMetadata metadata() throws IOException, InterruptedException {
    URI uri = metadataUri(base);
    HttpRequest request = newRequest(uri, nextRequestId(null)).GET().build();
    Reply reply = send(request, null);
    PdpMetadata metadata = reply.read(Json.MAPPER.constructType(PdpMetadata.class));
    String unusable = Endpoints.firstUnusable(metadata);
    if (unusable != null) {
      throw reply.malformed(
          "metadata URL " + unusable + " is not https with a host (AuthZEN 1.0 §10.1)", null);
    }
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
      String path, Object request, String requestId, Class<T> entity, Predicate<T> expected)
      throws IOException, InterruptedException {
    Reply reply = post(path, request, requestId);
    JavaType type = Json.MAPPER.getTypeFactory().constructParametricType(SearchBody.class, entity);
    SearchBody<T> body = reply.read(type);
    for (T result : body.results()) {
      if (!expected.test(result)) {
        throw reply.malformed(
            "search result " + result + " is not of the searched type or not a candidate (§8.3)",
            null);
      }
    }
    return new SearchResponse<>(body.results(), body.page(), body.context(), reply.requestId());
  }

  private <T> List<T> walkPages(PageRequest first, PageFetcher<T> fetcher)
      throws IOException, InterruptedException {
    if (first != null && first.limit() != null && first.limit() == 0) {
      throw new IllegalArgumentException(
          "a page limit of 0 returns no results and a token for the same position; it never ends");
    }
    List<T> results = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    PageRequest page = first;
    for (int pages = 0; pages < SEARCH_PAGES_MAX; pages++) {
      SearchResponse<T> response = fetcher.fetch(page);
      results.addAll(response.results());
      if (!response.hasNextPage()) {
        return results;
      }
      String token = response.page().nextToken();
      if (!seen.add(token)) {
        throw new AuthZenException(
            "PDP returned a next_token it had returned before",
            200,
            null,
            response.requestId(),
            -1,
            null);
      }
      page = page == null ? new PageRequest(token, null) : page.next(response.page());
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
    String id = nextRequestId(requestId);
    HttpRequest request =
        newRequest(endpoint(path), id)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(json))
            .build();
    return send(request, id);
  }

  private String nextRequestId(String requestId) throws IOException {
    if (requestId != null) {
      return requestId;
    }
    String generated = requestIds.get();
    if (generated == null) {
      throw new IOException("the requestIds supplier returned null");
    }
    return generated;
  }

  private URI endpoint(String path) {
    String prefix = pdp.endsWith("/") ? pdp.substring(0, pdp.length() - 1) : pdp;
    return URI.create(prefix + path);
  }

  private HttpRequest.Builder newRequest(URI uri, String requestId) throws IOException {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(uri)
            .timeout(timeout)
            .header("Accept", "application/json")
            .header(REQUEST_ID_HEADER, requestId);
    if (authorization != null) {
      String value = authorization.get();
      if (value == null) {
        throw new IOException("the authorization supplier returned null");
      }
      builder.header("Authorization", value);
    }
    return builder;
  }

  /**
   * Sends {@code request} and reads the whole response within the timeout. The timeout of {@link
   * HttpRequest} covers only the response headers, so the body is bounded here: a PDP that stalls
   * mid-body is an {@link HttpTimeoutException}, and the exchange is cancelled.
   *
   * @param sentId the request id that a 2xx answer must echo, or null to not require it
   */
  private Reply send(HttpRequest request, String sentId) throws IOException, InterruptedException {
    CompletableFuture<HttpResponse<byte[]>> future =
        httpClient.sendAsync(request, info -> new BoundedBody(responseBytesMax, info));
    HttpResponse<byte[]> response = await(future);
    String requestId = response.headers().firstValue(REQUEST_ID_HEADER).orElse(null);
    int status = response.statusCode();
    byte[] body = response.body();
    if (status < 200 || status > 299) {
      String error = errorMessage(body);
      throw new AuthZenException(
          "PDP answered " + status + (error == null ? "" : ": " + error),
          status,
          error,
          requestId,
          retryAfterSeconds(response),
          null);
    }
    Reply reply = new Reply(status, body, requestId);
    if (sentId != null && !sentId.equals(requestId)) {
      throw reply.malformed(
          "PDP echoed X-Request-ID "
              + (requestId == null ? "(none)" : requestId)
              + " for "
              + sentId
              + " (AuthZEN 1.0 §10.1.3)",
          null);
    }
    return reply;
  }

  private HttpResponse<byte[]> await(CompletableFuture<HttpResponse<byte[]>> future)
      throws IOException, InterruptedException {
    try {
      return future.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
    } catch (TimeoutException e) {
      future.cancel(true);
      throw new HttpTimeoutException("no complete response within " + timeout);
    } catch (InterruptedException e) {
      future.cancel(true);
      throw e;
    } catch (ExecutionException e) {
      Throwable cause = e.getCause();
      if (cause instanceof BoundedBody.TooLarge tooLarge) {
        throw new AuthZenException(
            tooLarge.getMessage(), tooLarge.status, null, tooLarge.requestId, -1, tooLarge);
      }
      if (cause instanceof IOException io) {
        throw io;
      }
      throw new IOException("request failed", cause);
    }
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
      String scheme = pdp.getScheme().toLowerCase(Locale.ROOT);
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
     * The timeout of each request, from sending it to having read the whole response.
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
     * Where request ids come from when a call does not pass one. Random UUIDs by default. A null
     * from the supplier fails the call with an {@link IOException}.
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
     * that authenticates callers (§11.2). Called once per request, so a token can rotate. A null
     * from the supplier fails the call with an {@link IOException}.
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
