package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import java.util.Optional;

/**
 * Secret scanning answers as GitHub gives them, each with a recognisable secret in every field that may hold it, for
 * the tests that prove the secret never reaches a screen, an error or a {@code toString}.
 */
public final class SecretScanningFixtures {

    /** A secret no real provider issued: the tests look for it, and for its distinctive middle, everywhere. */
    public static final String SECRET = "not-a-real-secret-LEAKEDsecretVALUE-doNotShow";

    /** A part of {@link #SECRET} that a cut or a wrap would still show. */
    public static final String SECRET_PART = "LEAKEDsecretVALUE";

    private SecretScanningFixtures() {}

    /** The security client against a local fake API, outside its package. */
    public static SecurityClient client(Token token, String endpoint) {
        return new SecurityClient(() -> Optional.of(token), endpoint);
    }

    /**
     * An open secret scanning alert, as the list and the alert read alone give it when GitHub is not asked to hide the
     * secret: the secret is in {@code secret}, in the comments and in the metadata.
     */
    public static String alert(int number, String validity, boolean bypassed) {
        return """
                {"number": %d, "state": "open", "created_at": "2026-11-28T09:00:00Z",
                 "updated_at": "2026-12-10T09:00:00Z",
                 "url": "https://api.github.com/repos/octocat/gh-luna/secret-scanning/alerts/%d",
                 "html_url": "https://github.com/octocat/gh-luna/security/secret-scanning/%d",
                 "locations_url": "https://api.github.com/repos/octocat/gh-luna/secret-scanning/alerts/%d/locations",
                 "resolution": null, "resolved_at": null, "resolved_by": null,
                 "resolution_comment": "rotated %s",
                 "secret_type": "github_personal_access_token",
                 "secret_type_display_name": "GitHub Personal Access Token",
                 "provider": "GitHub", "provider_slug": "github",
                 "secret": "%s",
                 "validity": "%s",
                 "publicly_leaked": true, "multi_repo": false, "is_base64_encoded": false,
                 "push_protection_bypassed": %s,
                 "push_protection_bypassed_by": {"login": "hubot"},
                 "push_protection_bypassed_at": "2026-11-28T08:59:00Z",
                 "push_protection_bypass_request_comment": "needed %s for the demo",
                 "metadata": [{"key": "secret-name", "value": "%s"}],
                 "first_location_detected": {"path": "config/app.yml", "start_line": 3, "end_line": 3,
                   "start_column": 10, "end_column": 50,
                   "blob_sha": "af5626b4a114abcb82d63db7c8082c3c4756e51b",
                   "commit_sha": "f14d7debf9775f957cf4f1e8176da0786431f72b"},
                 "has_more_locations": true}
                """.formatted(number, number, number, number, SECRET, SECRET, validity, bypassed, SECRET, SECRET);
    }

    /**
     * An open generic secret, an HTTP basic authentication header, as GitHub lists it only when its type is named: no
     * provider of its own, a validity GitHub never checks, and the secret in the same fields as {@link #alert}.
     */
    public static String generic(int number) {
        return alert(number, "unknown", false)
                .replace("\"github_personal_access_token\"", "\"http_basic_authentication_header\"")
                .replace("\"GitHub Personal Access Token\"", "\"HTTP basic authentication header\"")
                .replace(
                        "\"provider\": \"GitHub\", \"provider_slug\": \"github\"",
                        "\"provider\": \"Generic\", \"provider_slug\": \"generic\"")
                .replace("\"publicly_leaked\": true", "\"publicly_leaked\": false");
    }

    /**
     * The answer of a dismissal: the alert resolved as a false positive, the secret still in {@code secret}, in the
     * comments (the resolution's echoes the one sent) and in the metadata.
     */
    public static String resolved(int number) {
        return alert(number, "active", false)
                .replace("\"state\": \"open\"", "\"state\": \"resolved\"")
                .replace(
                        "\"resolution\": null, \"resolved_at\": null, \"resolved_by\": null",
                        "\"resolution\": \"false_positive\", \"resolved_at\": \"2026-12-12T12:00:00Z\","
                                + " \"resolved_by\": {\"login\": \"octocat\"}");
    }

    /** The first page of an alert's places: a commit, an issue comment and a pull request body. */
    public static String locations() {
        return """
                [{"type": "commit", "details": {"path": "config/app.yml", "start_line": 3, "end_line": 3,
                   "start_column": 10, "end_column": 50,
                   "blob_sha": "af5626b4a114abcb82d63db7c8082c3c4756e51b",
                   "blob_url": "https://api.github.com/repos/octocat/gh-luna/git/blobs/af5626b",
                   "commit_sha": "f14d7debf9775f957cf4f1e8176da0786431f72b",
                   "commit_url": "https://api.github.com/repos/octocat/gh-luna/git/commits/f14d7de",
                   "snippet": "token: %s"}},
                 {"type": "issue_comment", "details": {
                   "issue_comment_url": "https://api.github.com/repos/octocat/gh-luna/issues/comments/1081119451",
                   "html_url": "https://github.com/octocat/gh-luna/issues/12#issuecomment-1081119451"}},
                 {"type": "pull_request_body", "details": {
                   "pull_request_body_url": "https://api.github.com/repos/octocat/gh-luna/pulls/7"}}]
                """.formatted(SECRET);
    }
}
