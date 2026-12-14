package io.github.dyokto.omega.spiffe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dyokto.omega.authzen.Subject;
import io.spiffe.spiffeid.SpiffeId;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class WorkloadIdentityTest {

  @Test
  void aSpiffeIdBecomesTheSubjectOmegasCedarPdpExpects() {
    Subject subject = WorkloadIdentity.subject(SpiffeId.parse("spiffe://omega.local/java/app"));

    assertEquals("Spiffe", subject.type());
    assertEquals("spiffe://omega.local/java/app", subject.id());
    assertNull(subject.properties());
  }

  @Test
  void aSocketPathBecomesAnAbsoluteUnixAddress() {
    assertEquals(
        "unix:/run/omega/agent.sock",
        WorkloadIdentity.socketAddress(Path.of("/run/omega/agent.sock")));
    String relative = WorkloadIdentity.socketAddress(Path.of("agent.sock"));
    assertTrue(relative.startsWith("unix:/"), relative);
    assertTrue(relative.endsWith("/agent.sock"), relative);
  }
}
