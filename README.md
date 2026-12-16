# omega-java

[![ci](https://github.com/dyokto/omega-java/actions/workflows/ci.yml/badge.svg)](https://github.com/dyokto/omega-java/actions/workflows/ci.yml)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

> [!NOTE]
> Archived on 2026-12-17. Nobody was using it, and the work goes to [dyokto/visado](https://github.com/dyokto/visado) and [dyokto/demo](https://github.com/dyokto/demo) for now. The code still works against the omega version it was tested with. Open an issue on [dyokto/omega](https://github.com/dyokto/omega) if you need it back.

Java client for [omega](https://github.com/dyokto/omega). It asks omega's [AuthZEN 1.0](https://openid.net/specs/authorization-api-1_0-final.html) endpoints for access decisions, and reads the workload's own X.509-SVID from `omega agent` through [java-spiffe](https://github.com/spiffe/java-spiffe).

> [!IMPORTANT]
> Pre-release. Nothing is published to Maven Central yet; build it from source. The API can change before 0.1.0.

## Modules

| Artifact | What it does | Depends on |
| --- | --- | --- |
| `io.github.dyokto:omega-authzen` | AuthZEN 1.0 client on `java.net.http`: Access Evaluation (§6), Access Evaluations (§7), Subject / Resource / Action Search (§8), PDP metadata (§9) | Jackson 2 |
| `io.github.dyokto:omega-spiffe` | An `X509Source` on `omega agent`'s Workload API socket, and the AuthZEN subject for its SVID | `omega-authzen`, java-spiffe-core 0.10.0 |

Java 21 or later.

## Use

```java
try (X509Source source =
    WorkloadIdentity.x509Source(Path.of("/run/omega/agent.sock"), Duration.ofSeconds(30))) {
  AuthZenClient omega = AuthZenClient.builder(URI.create("http://127.0.0.1:8080")).build();

  EvaluationResponse response = omega.evaluation(
      EvaluationRequest.of(
          WorkloadIdentity.subject(source),          // {"type":"Spiffe","id":"spiffe://..."}
          Action.of("read"),
          Resource.of("HttpPath", "/api/orders")));

  if (!response.allowed()) {
    // deny
  }
}
```

A deny is `allowed() == false`. Everything else that goes wrong is an `IOException`: a non-2xx status or a body that is not a valid AuthZEN response is an `AuthZenException` (a subclass) with the status, omega's error message, the echoed request id and `Retry-After`. Catch `IOException` and deny, and the PEP fails closed.

`omega-spiffe` needs java-spiffe's Workload API transport for the platform at runtime: `io.spiffe:grpc-netty-linux`, `grpc-netty-macos` or `grpc-netty-macos-aarch64`, version 0.10.0 (or import `io.spiffe:java-spiffe-bom`). See [e2e/pom.xml](e2e/pom.xml).

To build and install the jars locally:

```bash
mvn install
```

## What works

- `evaluation`, `evaluations` (top-level defaults, `options.evaluations_semantic`) and `searchSubject` / `searchResource` / `searchAction`, each with an optional request id. Without one, a random UUID is sent as `X-Request-ID`. A 2xx answer that does not echo the same id is refused (§10.1.3 makes the echo a MUST).
- A batch answer is checked against its semantic: `execute_all` must answer every entry, and a short-circuited answer must end on the decision that stops it. `allPermitted()` is true only when every entry was evaluated and permitted.
- Search in both shapes omega accepts: the spec's type-only pattern (omega needs `--authzen-search-entity-store`) and omega's candidate lists (`subjects`, `resources`, `actions`). `searchSubjectAll` and the other two walk `next_token` to the end, including the empty pages omega can return mid-search, and stop after 1000 pages or on a `next_token` they have seen before. They refuse a page limit of 0, which omega answers with a token for the same position.
- Search results are checked (§8.3): each has the type searched for, and, for a candidate-list search, is one of the candidates.
- `metadata()` reads `/.well-known/authzen-configuration` and refuses a document whose `policy_decision_point` is not the URL the client was built with (§9.2.3), or that holds a URL that is not `https` with a host (plain `http` is accepted for a loopback host only).
- Responses are read strictly: a missing or non-boolean `decision`, a duplicate key, a missing `results` or `next_token`, a null entry, or a body over 1 MiB is an `AuthZenException`. The timeout covers the whole response, body included. Unknown keys are ignored, as §9.2.2 and §5.5.1 allow; omega's top-level `reasons` is read from `context.reasons` instead.
- `WorkloadIdentity` opens java-spiffe's `DefaultX509Source` on a socket path or `SPIFFE_ENDPOINT_SOCKET`, and turns an SVID or SPIFFE ID into the `Spiffe` subject omega's Cedar policies match.

`scripts/e2e.sh` checks all of this against a real `omega server` and `omega agent`, in CI on every push.

## What does not

- No mutual TLS helper. omega's AuthZEN endpoints are plain HTTP unless you put TLS in front; pass your own `HttpClient` (for example with an `SSLContext` from java-spiffe-provider) to `AuthZenClient.builder(...).httpClient(...)`. For a gateway that wants a token, `authorization(...)` sets the `Authorization` header per request.
- No JWT-SVIDs, no token exchange, no omega admin API (domains, policies, SVID issuance).
- No signed metadata (§9.1.3) and no capabilities (§9.1.2); omega serves neither.
- No retries. A 503 from a non-leader replica comes back as an exception with `retryAfter()`; retrying is the caller's choice.
- Not on Maven Central.

## License

Apache-2.0. See [LICENSE](LICENSE).
