package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Which classic scope lets the security popup read the alerts: repo covers them, security_events reads them too. */
class DiagnosisTest {

    private static Diagnosis.Account.SignedIn signedIn(Optional<List<String>> scopes) {
        return new Diagnosis.Account.SignedIn("GH_TOKEN", Diagnosis.TokenKind.CLASSIC, "octocat", scopes);
    }

    @Test
    void repoReadsTheSecurityAlerts() {
        assertEquals(
                Optional.of("repo"),
                signedIn(Optional.of(List.of("read:org", "repo"))).securityScope());
        assertEquals(
                Optional.of("repo"),
                signedIn(Optional.of(List.of("security_events", "repo"))).securityScope());
    }

    @Test
    void securityEventsReadsThemWithoutRepo() {
        assertEquals(
                Optional.of("security_events"),
                signedIn(Optional.of(List.of("public_repo", "security_events"))).securityScope());
    }

    @Test
    void neitherReadsThem() {
        assertEquals(
                Optional.empty(),
                signedIn(Optional.of(List.of("public_repo", "read:org"))).securityScope());
    }

    @Test
    void aFineGrainedTokenTellsNoScope() {
        assertEquals(Optional.empty(), signedIn(Optional.empty()).securityScope());
    }

    @Test
    void securityEventsIsNotRequiredSoMostGhLoginsAreNotFlagged() {
        assertEquals(
                List.of(),
                signedIn(Optional.of(List.of("repo", "workflow", "delete_repo", "read:org", "user")))
                        .missing());
    }
}
