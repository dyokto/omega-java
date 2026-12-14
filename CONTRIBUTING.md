# Contributing

The [Dyokto contributing guide](https://github.com/dyokto/.github/blob/main/CONTRIBUTING.md) applies: one logical change per pull request, Conventional Commits, a DCO sign-off on every commit (`git commit -s`), and tests that include the case that must be refused. Code follows the [Dyokto style](https://github.com/dyokto/.github/blob/main/STYLE.md); AI-assisted contributions follow the [AI policy](https://github.com/dyokto/.github/blob/main/AI_POLICY.md).

## Checks

Java 21 or later and Maven 3.9 or later. CI runs these; run them before opening a pull request:

```bash
mvn verify                 # compile, unit tests, Spotless (google-java-format), Checkstyle, javadoc lint
mvn spotless:apply         # reformat
./scripts/e2e.sh           # end-to-end tests against a real omega server and agent (needs Go and curl)
```

`scripts/e2e.sh` builds omega at the commit pinned in the script, starts `omega server` with the policies in [e2e/policies](e2e/policies) and `omega agent` with the current UID mapped to `spiffe://omega.local/java/app`, then runs `mvn -Pe2e verify`. Set `OMEGA_BIN` to use an omega binary you already have.

## Rules for this repository

- Every wire format cites the section of the [AuthZEN 1.0 Final](https://openid.net/specs/authorization-api-1_0-final.html) spec it implements, in a doc comment.
- A response that cannot be read as the spec describes is an `AuthZenException`, never a deny or a permit.
- A behaviour change to a call against omega comes with a case in `e2e/`.
- New dependencies need a sentence in the pull request on what they replace. `omega-authzen` depends on Jackson only.
