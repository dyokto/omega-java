package io.github.dyokto.omega.authzen;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;

/**
 * The PDP answered with an error status (AuthZEN 1.0 §10.1.2), or with a body that is not a valid
 * AuthZEN response.
 *
 * <p>It is an {@link IOException}, so a PEP that denies on any {@code IOException} also denies on
 * this. A deny is never an exception: it is a 200 with {@code "decision": false}.
 */
public final class AuthZenException extends IOException {

  private static final long serialVersionUID = 1L;

  /** The status code; 200 when the status was fine and the body was not. */
  private final int statusCode;

  /** The error message the PDP sent, or null. */
  private final String error;

  /** The echoed {@code X-Request-ID}, or null. */
  private final String requestId;

  /** The {@code Retry-After} delay in seconds, or -1 when the PDP sent none. */
  private final long retryAfterSeconds;

  AuthZenException(
      String message,
      int statusCode,
      String error,
      String requestId,
      long retryAfterSeconds,
      Throwable cause) {
    super(message, cause);
    this.statusCode = statusCode;
    this.error = error;
    this.requestId = requestId;
    this.retryAfterSeconds = retryAfterSeconds;
  }

  /**
   * The HTTP status code. 200 means the status was fine and the body could not be read.
   *
   * @return the status code
   */
  public int statusCode() {
    return statusCode;
  }

  /**
   * The error message from the body. omega sends {@code {"error": "..."}}; a plain-text body (the
   * spec's §10.1.2 table) is returned as is.
   *
   * @return the message, if any
   */
  public Optional<String> error() {
    return Optional.ofNullable(error);
  }

  /**
   * The {@code X-Request-ID} the PDP returned with the error (§10.1.3).
   *
   * @return the request id, if any
   */
  public Optional<String> requestId() {
    return Optional.ofNullable(requestId);
  }

  /**
   * The delay from a {@code Retry-After} header given in seconds. omega sends {@code Retry-After:
   * 1} with a 503 from a replica that is not the leader.
   *
   * @return the delay, if the PDP sent one in seconds
   */
  public Optional<Duration> retryAfter() {
    if (retryAfterSeconds < 0) {
      return Optional.empty();
    }
    return Optional.of(Duration.ofSeconds(retryAfterSeconds));
  }
}
