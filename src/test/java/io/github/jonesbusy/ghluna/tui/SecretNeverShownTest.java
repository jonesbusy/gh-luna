package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecretScanningFixtures;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A secret scanning alert's secret never reaches the screen: GitHub's answers below hold it in every field that may (the
 * {@code secret}, the comments, the metadata, a place's snippet, an error's body), and it is looked for in the alert
 * records, the model's state, the errors and each frame drawn, from the list to the alert read alone. The failure
 * messages here never print a frame, so a failing test does not show it either.
 */
class SecretNeverShownTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final String BASE = "/repos/octocat/gh-luna/secret-scanning/alerts";
    private static final String GENERIC = "&secret_type=" + String.join(",", SecretScanningAlert.GENERIC_TYPES);

    private record Reply(int status, String body) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            // A read is known by its address alone, a change by its method too
            String method = exchange.getRequestMethod();
            String key = (method.equals("GET") ? "" : method + " ") + exchange.getRequestURI();
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}"));
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        replies.put(
                BASE + "?state=open&per_page=100&hide_secret=true",
                new Reply(
                        200,
                        "[" + SecretScanningFixtures.alert(3, "active", true) + ","
                                + SecretScanningFixtures.alert(4, "unknown", false) + "]"));
        // The generic secrets, listed apart, then one read alone
        replies.put(
                BASE + "?state=open&per_page=100&hide_secret=true" + GENERIC,
                new Reply(200, "[" + SecretScanningFixtures.generic(6) + "]"));
        replies.put(BASE + "?per_page=100&hide_secret=true" + GENERIC, new Reply(200, "[]"));
        replies.put(BASE + "/6?hide_secret=true", new Reply(200, SecretScanningFixtures.generic(6)));
        replies.put(BASE + "/6/locations?per_page=100", new Reply(200, SecretScanningFixtures.locations()));
        replies.put(
                "PATCH " + BASE + "/6?hide_secret=true",
                new Reply(200, SecretScanningFixtures.generic(6).replace("\"open\"", "\"resolved\"")));
        replies.put(BASE + "/3?hide_secret=true", new Reply(200, SecretScanningFixtures.alert(3, "active", true)));
        // With the closed alerts, a resolved one whose comment holds the secret
        replies.put(
                BASE + "?per_page=100&hide_secret=true",
                new Reply(
                        200,
                        "[" + SecretScanningFixtures.alert(4, "unknown", false) + ","
                                + SecretScanningFixtures.resolved(5) + "]"));
        replies.put(BASE + "/5?hide_secret=true", new Reply(200, SecretScanningFixtures.resolved(5)));
        replies.put(BASE + "/5/locations?per_page=100", new Reply(200, SecretScanningFixtures.locations()));
        // Reopening it answers the alert with its secret and the old resolution comment
        replies.put(
                "PATCH " + BASE + "/5?hide_secret=true",
                new Reply(200, SecretScanningFixtures.alert(5, "active", false)));
        replies.put(BASE + "/3/locations?per_page=100", new Reply(200, SecretScanningFixtures.locations()));
        replies.put(BASE + "/4?hide_secret=true", new Reply(200, SecretScanningFixtures.alert(4, "unknown", false)));
        replies.put(
                BASE + "/4/locations?per_page=100",
                new Reply(502, "{\"message\":\"Bad Gateway\",\"secret\":\"" + SecretScanningFixtures.SECRET + "\"}"));
        // The dismissal's answer holds the secret and echoes the comment; the other alert's refusal holds it too
        replies.put("PATCH " + BASE + "/3?hide_secret=true", new Reply(200, SecretScanningFixtures.resolved(3)));
        replies.put(
                "PATCH " + BASE + "/4?hide_secret=true",
                new Reply(
                        422,
                        "{\"message\":\"Validation Failed\",\"secret\":\"" + SecretScanningFixtures.SECRET
                                + "\",\"resolution_comment\":\"" + SecretScanningFixtures.SECRET + "\"}"));
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private SecurityClient client() {
        return SecretScanningFixtures.client(
                TOKEN, "http://127.0.0.1:" + server.getAddress().getPort());
    }

    /** Fails without printing {@code text}, which would show the secret it holds. */
    private static void assertHidden(String where, String text) {
        assertFalse(text.contains(SecretScanningFixtures.SECRET_PART), "the secret shows in " + where);
        assertFalse(text.contains(TOKEN.value()), "the token shows in " + where);
    }

    private static void assertNoFrameShowsIt(String where, AppModel model) {
        for (int[] size : new int[][] {{60, 16}, {80, 24}, {120, 24}, {200, 50}, {300, 80}}) {
            assertHidden(where + " at " + size[0] + "x" + size[1], ScreensGoldenTest.frame(model, size[0], size[1]));
        }
        assertHidden(where + " (the model's state)", model.state().toString());
    }

    /** The secret scanning tab of a repository's security popup. */
    private static Effect.LoadSecurityAlerts secretTab(AppModel model) {
        model.update(Command.SECURITY);
        Effect.LoadSecurityAlerts load;
        do {
            load = assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        } while (load.kind() != SecurityKind.SECRET_SCANNING);
        return load;
    }

    private static AppModel repository() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        return model;
    }

    @Test
    void theSecretReachesNeitherTheRecordsNorTheFramesNorTheErrors() throws IOException {
        SecurityClient client = client();
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = secretTab(model);

        SecurityClient.Listed listed = client.alerts(PullFixtures.GH_LUNA, load.kind());
        assertTrue(listed.alerts().size() == 3, "the default and the generic alerts are read");
        for (SecurityAlert alert : listed.alerts()) {
            assertHidden("a listed alert", alert.toString());
            assertHidden(
                    "a listed alert's description", SecurityModel.alertDescription(alert, AppView.readerTextWidth(80)));
        }
        model.security().onSecurityAlerts(load.requestId(), listed);
        assertNoFrameShowsIt("the list", model);

        // The alert read alone, with its places
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        assertNoFrameShowsIt("the alert while it is read", model);
        SecurityAlert full = client.alert(PullFixtures.GH_LUNA, read.kind(), read.id());
        assertHidden("the alert read alone", full.toString());
        assertTrue(((SecretScanningAlert) full).locations().size() == 3, "every place is read");
        model.security().onSecurityAlert(read.requestId(), full);
        assertNoFrameShowsIt("the alert", model);
        for (int scroll = 0; scroll < 10; scroll++) {
            model.update(Command.MOVE_DOWN);
        }
        assertNoFrameShowsIt("the alert scrolled", model);
        model.update(Command.CLOSE_OVERLAY);

        // The other alert, whose places GitHub fails to give with the secret in its body
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlert failing = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        SecurityAlert unplaced = client.alert(PullFixtures.GH_LUNA, failing.kind(), failing.id());
        assertHidden("the alert without its places", unplaced.toString());
        model.security().onSecurityAlert(failing.requestId(), unplaced);
        assertNoFrameShowsIt("the alert without its places", model);
        model.update(Command.CLOSE_OVERLAY);

        // The generic secret, read alone with its places
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlert generic = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        assertTrue(generic.id().equals("6"), "the generic alert is read");
        SecurityAlert header = client.alert(PullFixtures.GH_LUNA, generic.kind(), generic.id());
        assertHidden("the generic alert read alone", header.toString());
        assertTrue(((SecretScanningAlert) header).generic(), "the generic alert says so");
        model.security().onSecurityAlert(generic.requestId(), header);
        assertNoFrameShowsIt("the generic alert", model);
    }

    /** The generic secrets' next page is asked with the secret hidden, whatever GitHub's link kept of the query. */
    @Test
    void theSecretReachesNoScreenOfTheGenericSecretsNextPage() throws IOException {
        SecurityClient client = client();
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = secretTab(model);
        String page = BASE + "?state=open&per_page=100" + GENERIC + "&page=2";
        replies.put(page + "&hide_secret=true", new Reply(200, "[" + SecretScanningFixtures.generic(7) + "]"));
        SecurityClient.Listed listed = client.alerts(PullFixtures.GH_LUNA, load.kind());
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(listed.alerts(), List.of(page)));
        Effect.LoadMoreSecurityAlerts more =
                assertInstanceOf(Effect.LoadMoreSecurityAlerts.class, model.update(Command.END));
        SecurityClient.Listed next = client.more(more.kind(), more.next());
        assertTrue(next.alerts().size() == 1, "the generic alert of the next page is read");
        assertHidden("the next page's alert", next.alerts().getFirst().toString());
        model.security().onMoreSecurityAlerts(more.requestId(), next);
        assertNoFrameShowsIt("the list with the next page", model);
    }

    @Test
    void theSecretReachesNeitherTheDismissalNorItsAnswerNorItsRefusal() throws IOException {
        SecurityClient client = client();
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = secretTab(model);
        model.security().onSecurityAlerts(load.requestId(), client.alerts(PullFixtures.GH_LUNA, load.kind()));

        // The alert read alone, then dismissed from its page: every step drawn
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), client.alert(PullFixtures.GH_LUNA, read.kind(), read.id()));
        model.update(Command.CLOSE);
        assertNoFrameShowsIt("the reasons", model);
        model.update(Command.OPEN);
        "rotated".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertNoFrameShowsIt("the comment", model);
        model.update(Command.OPEN);
        assertNoFrameShowsIt("the confirmation", model);
        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        assertNoFrameShowsIt("the dismissal under way", model);
        SecurityAlert resolved =
                client.dismiss(PullFixtures.GH_LUNA, dismiss.alert(), dismiss.reason(), dismiss.comment());
        assertHidden("the dismissal's answer", resolved.toString());
        assertTrue(resolved.state().equals("resolved"), "the answer is read");
        model.security().onAlertDismissed(dismiss.requestId(), (SecretScanningAlert) resolved);
        assertNoFrameShowsIt("the resolved alert", model);
        model.update(Command.CLOSE_OVERLAY);

        // The other alert, whose dismissal GitHub refuses with the secret in its body
        model.update(Command.MOVE_DOWN);
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlert refusedDismissal = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        assertTrue(refusedDismissal.alert().id().equals("4"), "the other alert is dismissed");
        IOException refused = assertThrows(
                IOException.class,
                () -> client.dismiss(
                        PullFixtures.GH_LUNA,
                        refusedDismissal.alert(),
                        refusedDismissal.reason(),
                        refusedDismissal.comment()));
        assertHidden("the refusal", refused.getMessage());
        assertHidden("the refusal's text", refused.toString());
        model.security().onAlertDismissFailure(refusedDismissal.requestId(), refused.getMessage());
        assertNoFrameShowsIt("the refused dismissal", model);
    }

    /**
     * The filter sees only what the rows show: neither the secret nor the comments and metadata that repeat it, so
     * typing them matches no alert.
     */
    @Test
    void theFilterNeverMatchesTheSecretNorWhatMayRepeatIt() throws IOException {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = secretTab(model);
        model.security().onSecurityAlerts(load.requestId(), client().alerts(PullFixtures.GH_LUNA, load.kind()));
        RepoPopup.Security popup =
                (RepoPopup.Security) model.state().repoPopup().orElseThrow();
        assertTrue(popup.rows().size() == 3, "every alert is listed");
        for (String keyword : List.of(
                SecretScanningFixtures.SECRET_PART, "rotated", "demo", "secret-name", "token: not", "snippet")) {
            model.update(Command.START_FILTER);
            keyword.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
            popup = (RepoPopup.Security) model.state().repoPopup().orElseThrow();
            assertTrue(popup.rows().isEmpty(), "a keyword the rows do not show matches an alert");
            model.update(Command.CLOSE_OVERLAY);
        }
        // What the rows show still matches
        model.update(Command.START_FILTER);
        "personal".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        popup = (RepoPopup.Security) model.state().repoPopup().orElseThrow();
        assertTrue(popup.rows().size() == 2, "the kind of secret matches");
        assertNoFrameShowsIt("the filtered list", model);
    }

    /** A resolved alert, listed with c, keeps its resolution comment (which repeats the secret) off every screen. */
    @Test
    void theSecretReachesNoScreenOfAResolvedAlertListedWithTheClosedOnes() throws IOException {
        SecurityClient client = client();
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = secretTab(model);
        model.security().onSecurityAlerts(load.requestId(), client.alerts(PullFixtures.GH_LUNA, load.kind()));
        Effect.LoadSecurityAlerts closed =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.CHANGE_SCOPE));
        SecurityClient.Listed listed = client.alerts(PullFixtures.GH_LUNA, closed.kind(), closed.closed());
        assertTrue(listed.alerts().size() == 2, "the open and the resolved alert are read");
        for (SecurityAlert alert : listed.alerts()) {
            assertHidden("a listed alert", alert.toString());
        }
        model.security().onSecurityAlerts(closed.requestId(), listed);
        assertNoFrameShowsIt("the list with a resolved alert", model);
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        assertTrue(read.id().equals("5"), "the resolved alert is read");
        SecurityAlert full = client.alert(PullFixtures.GH_LUNA, read.kind(), read.id());
        assertHidden("the resolved alert", full.toString());
        model.security().onSecurityAlert(read.requestId(), full);
        assertNoFrameShowsIt("the resolved alert's page", model);
        assertTrue(ScreensGoldenTest.frame(model, 120, 24).contains("Resolved"), "the page says how it was resolved");

        // Reopened from its page: the confirmation, the call under way and GitHub's answer
        model.update(Command.CLOSE);
        assertNoFrameShowsIt("the reopening's confirmation", model);
        Effect.ReopenAlert reopen = assertInstanceOf(Effect.ReopenAlert.class, model.update(Command.OPEN));
        assertNoFrameShowsIt("the reopening under way", model);
        SecurityAlert reopened = client.reopen(PullFixtures.GH_LUNA, reopen.alert());
        assertHidden("the reopening's answer", reopened.toString());
        model.security().onAlertReopened(reopen.requestId(), (SecretScanningAlert) reopened);
        assertNoFrameShowsIt("the reopened alert", model);
    }

    /** Both alerts resolved together: every step drawn, GitHub's answers and its refusal never show the secret. */
    @Test
    void theSecretReachesNoScreenOfABulkResolution() throws Exception {
        SecurityClient client = client();
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = secretTab(model);
        model.security().onSecurityAlerts(load.requestId(), client.alerts(PullFixtures.GH_LUNA, load.kind()));
        model.update(Command.MARK_ALL);
        model.update(Command.CLOSE);
        assertNoFrameShowsIt("the reasons of several", model);
        model.update(Command.OPEN);
        "rotated".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        model.update(Command.OPEN);
        assertNoFrameShowsIt("the confirmation of several", model);
        Effect.DismissAlerts dismiss = assertInstanceOf(Effect.DismissAlerts.class, model.update(Command.OPEN));
        // The answers come from the client's threads side by side
        List<Runnable> answers = Collections.synchronizedList(new ArrayList<>());
        client.dismissAll(
                PullFixtures.GH_LUNA, dismiss.alerts(), dismiss.reason(), dismiss.comment(), (alert, result) -> {
                    assertHidden("an answer of several", result.toString());
                    answers.add(() -> model.security().onAlertDismissStep(dismiss.requestId(), alert, result));
                });
        answers.getFirst().run();
        assertNoFrameShowsIt("the progress", model);
        answers.subList(1, answers.size()).forEach(Runnable::run);
        model.security().onAlertsDismissed(dismiss.requestId());
        assertTrue(
                ((RepoPopup.Security) model.state().repoPopup().orElseThrow())
                        .dismissal()
                        .orElseThrow()
                        .finishedWithFailures(),
                "the refusal is listed");
        assertNoFrameShowsIt("the refusals listed", model);
    }

    /** y on a secret scanning alert copies the kind of secret, never the secret. */
    @Test
    void yCopiesTheKindOfSecretNeverTheSecret() throws IOException {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = secretTab(model);
        model.security().onSecurityAlerts(load.requestId(), client().alerts(PullFixtures.GH_LUNA, load.kind()));
        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA));
        assertTrue(copy.text().equals("github_personal_access_token"), "the kind of secret is copied");
        assertHidden("what y copies", copy.toString());
        assertHidden("what y copies again", model.update(Command.COPY_SHA).toString());
    }

    /** The fake API answers only the reads that ask GitHub to hide the secret: any other is a 404 that fails above. */
    @Test
    void theAlertHasNoFieldThatMayHoldTheSecret() {
        assertTrue(
                Stream.of(SecretScanningAlert.class.getRecordComponents())
                        .map(component -> component.getName().toLowerCase(Locale.ROOT))
                        .noneMatch(name -> name.matches("secret|.*comment.*|metadata|snippet")),
                "the record has a field that may hold the secret");
    }
}
