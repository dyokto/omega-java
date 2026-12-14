package io.github.dyokto.omega.spiffe;

import io.github.dyokto.omega.authzen.Subject;
import io.spiffe.exception.SocketEndpointAddressException;
import io.spiffe.exception.X509SourceException;
import io.spiffe.spiffeid.SpiffeId;
import io.spiffe.svid.x509svid.X509Svid;
import io.spiffe.workloadapi.DefaultX509Source;
import io.spiffe.workloadapi.X509Source;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;

/**
 * The workload's own identity, read from {@code omega agent}'s SPIFFE Workload API with
 * java-spiffe, and turned into the AuthZEN subject omega's Cedar PDP expects.
 *
 * <p>{@code omega agent} speaks the same Workload API as SPIRE, so the source is java-spiffe's
 * {@link DefaultX509Source}: it waits for the first X.509-SVID and bundles, and keeps them current
 * as the agent rotates them. Close it when the workload shuts down.
 */
public final class WorkloadIdentity {

  private WorkloadIdentity() {}

  /**
   * An X.509 source on the Workload API socket named by {@code SPIFFE_ENDPOINT_SOCKET}.
   *
   * @param initTimeout how long to wait for the first SVID; zero waits without a deadline
   * @return the source, holding an SVID
   * @throws SocketEndpointAddressException if {@code SPIFFE_ENDPOINT_SOCKET} is unset or invalid
   * @throws X509SourceException if no SVID arrives in time
   */
  public static X509Source x509Source(Duration initTimeout)
      throws SocketEndpointAddressException, X509SourceException {
    Objects.requireNonNull(initTimeout, "initTimeout");
    var options = DefaultX509Source.X509SourceOptions.builder().initTimeout(initTimeout).build();
    return DefaultX509Source.newSource(options);
  }

  /**
   * An X.509 source on the Workload API socket at {@code socket}, the path given to {@code omega
   * agent --socket}.
   *
   * @param socket the Unix domain socket path
   * @param initTimeout how long to wait for the first SVID; zero waits without a deadline
   * @return the source, holding an SVID
   * @throws SocketEndpointAddressException if the path does not make a valid socket address
   * @throws X509SourceException if no SVID arrives in time
   */
  public static X509Source x509Source(Path socket, Duration initTimeout)
      throws SocketEndpointAddressException, X509SourceException {
    Objects.requireNonNull(initTimeout, "initTimeout");
    var options =
        DefaultX509Source.X509SourceOptions.builder()
            .spiffeSocketPath(socketAddress(socket))
            .initTimeout(initTimeout)
            .build();
    return DefaultX509Source.newSource(options);
  }

  /**
   * The Workload API address for a socket path: {@code unix:} and the absolute path (SPIFFE
   * Workload Endpoint §4).
   *
   * @param socket the socket path
   * @return the address
   */
  public static String socketAddress(Path socket) {
    Objects.requireNonNull(socket, "socket");
    return "unix:" + socket.toAbsolutePath().normalize();
  }

  /**
   * The subject for the source's current X.509-SVID.
   *
   * @param source the source
   * @return a subject of type {@value Subject#SPIFFE_TYPE} with the SVID's SPIFFE ID
   */
  public static Subject subject(X509Source source) {
    Objects.requireNonNull(source, "source");
    return subject(source.getX509Svid());
  }

  /**
   * The subject for an X.509-SVID.
   *
   * @param svid the SVID
   * @return a subject of type {@value Subject#SPIFFE_TYPE} with the SVID's SPIFFE ID
   */
  public static Subject subject(X509Svid svid) {
    Objects.requireNonNull(svid, "svid");
    return subject(svid.getSpiffeId());
  }

  /**
   * The subject for a SPIFFE ID.
   *
   * @param spiffeId the SPIFFE ID
   * @return a subject of type {@value Subject#SPIFFE_TYPE}
   */
  public static Subject subject(SpiffeId spiffeId) {
    Objects.requireNonNull(spiffeId, "spiffeId");
    return Subject.spiffe(spiffeId.toString());
  }
}
