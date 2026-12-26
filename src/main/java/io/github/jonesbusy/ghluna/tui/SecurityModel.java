package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AppModel.DEFAULT_PAGE_ROWS;
import static io.github.jonesbusy.ghluna.tui.AppModel.FAR;
import static io.github.jonesbusy.ghluna.tui.AppModel.browse;
import static io.github.jonesbusy.ghluna.tui.AppModel.scrollStep;
import static io.github.jonesbusy.ghluna.tui.AppModel.withoutLast;

import io.github.jonesbusy.ghluna.github.AlertClosure;
import io.github.jonesbusy.ghluna.github.CodeScanningAlert;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.FixingPull;
import io.github.jonesbusy.ghluna.github.Notification;
import io.github.jonesbusy.ghluna.github.NumberedAlert;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * The transitions of the security popup: its lists, the page of an alert, a dismissal, and the answers to each. {@link
 * AppModel} gives it the keys and the answers, and it reaches the rest of the screen through {@link ModelHost} alone.
 * Not thread safe, as the model is not.
 */
final class SecurityModel {

    private final ModelHost host;

    /**
     * What each repository's security popup last showed during the session: the kind {@code $} opens on, and the kinds
     * GitHub refused, whose tabs read dimmed.
     */
    private final Map<RepoRef, SecurityMemory> securityMemory = new HashMap<>();

    /** The kind a repository's security popup last showed, and the kinds GitHub refused there. */
    private record SecurityMemory(SecurityKind kind, Set<SecurityKind> refused) {}

    SecurityModel(ModelHost host) {
        this.host = host;
    }

    /** The security popup again: what answered while a file or another repository was shown was dropped, and is asked again. */
    Effect backToSecurity(RepoPopup.Security shown) {
        RepoRef repo = host.state().open().repo();
        RepoPopup.Security security = shown;
        List<Effect> effects = new ArrayList<>();
        if (security.paging().reading()
                || (security.alerts().isEmpty() && security.failure().isEmpty())) {
            long id = host.nextId();
            security = security.rereading(id);
            effects.add(new Effect.LoadSecurityAlerts(id, repo, security.kind(), security.closed()));
        } else if (security.paging().growing() != 0) {
            long id = host.nextId();
            security = security.growing(id);
            effects.add(new Effect.LoadMoreSecurityAlerts(
                    id, security.kind(), security.paging().next()));
        }
        Optional<RepoPopup.Security.AlertPage> page = security.page();
        if (page.isPresent() && page.get().reading()) {
            long id = host.nextId();
            security = security.withPage(Optional.of(page.get().rereading(id)));
            SecurityAlert alert = page.get().alert();
            effects.add(new Effect.LoadSecurityAlert(id, repo, alert.kind(), alert.id()));
        } else if (page.isPresent()
                && page.get().lookingForFix()
                && page.get().alert() instanceof DependabotAlert alert) {
            long id = host.nextId();
            security = security.withPage(Optional.of(page.get().lookingAgain(id)));
            effects.add(new Effect.LoadFixingPull(id, repo, alert));
        }
        host.setRepoPopup(security.withFixes(security.fixes().interrupted()));
        // Alerts on their way bring their own lookup, which knows the new ones
        if (!security.paging().reading()) {
            effects.add(lookUpFixes());
        }
        return Effect.all(effects);
    }

    /** The key $: the open security alerts of the repository, of {@code kind}. */
    Effect openSecurity(SecurityKind kind) {
        long id = host.nextId();
        Optional<SecurityMemory> memory =
                Optional.ofNullable(securityMemory.get(host.state().open().repo()));
        SecurityKind shown = memory.map(SecurityMemory::kind).orElse(kind);
        host.setRepoPopup(RepoPopup.Security.loading(
                shown,
                id,
                RepoPopup.Security.Choices.refusing(
                                memory.map(SecurityMemory::refused).orElse(Set.of()))
                        .over(host.state().open().work().section())));
        return new Effect.LoadSecurityAlerts(id, host.state().open().repo(), shown);
    }

    /** Keeps what the popup shows for the next {@code $} in the same repository during the session. */
    private void rememberSecurity() {
        if (host.state().open() != null
                && host.state().open().work().popup().orElse(null) instanceof RepoPopup.Security security) {
            securityMemory.put(
                    host.state().open().repo(),
                    new SecurityMemory(security.kind(), security.choices().refused()));
        }
    }

    /**
     * The security popup: the arrows choose an alert and Enter reads it in full, r reads the alerts again and o opens
     * the one under the cursor on GitHub, or the repository's security tab. Esc closes.
     */
    Effect securityCommand(RepoPopup.Security security, Command command) {
        if (security.dismissal().isPresent()) {
            return dismissalCommand(security, security.dismissal().get(), command);
        }
        if (command == Command.CLOSE) {
            return proposeDismissal(security);
        }
        if (security.page().isPresent()) {
            return alertCommand(security, security.page().get(), command);
        }
        if (security.typing()) {
            return securityFilterCommand(security, command);
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case START_FILTER ->
                security.alerts().isEmpty()
                        ? Effect.NONE
                        : host.setRepoPopup(
                                security.withFilter(security.filter().withTyping(true)));
            // c includes the closed alerts of the kind, or not; the advisories list every state already
            case CHANGE_SCOPE -> {
                if (security.kind() == SecurityKind.ADVISORIES) {
                    yield Effect.NONE;
                }
                long id = host.nextId();
                RepoPopup.Security toggled =
                        security.withClosed(!security.closed()).rereading(id);
                host.setRepoPopup(toggled);
                yield new Effect.LoadSecurityAlerts(id, host.state().open().repo(), toggled.kind(), toggled.closed());
            }
            case MARK -> markSecurity(security);
            case COPY_SHA ->
                security.selected()
                        .map(alert -> copyIdentifier(security, alert))
                        .orElse(Effect.NONE);
            case MARK_ALL -> markAllSecurity(security);
            // S offers the kind's orders in the popup the other lists use
            case SORT -> {
                List<AlertSort> choices = AlertSort.choices(security.kind());
                List<String> options = choices.stream()
                        .map(sort -> sort.label(security.kind()))
                        .toList();
                int current = Math.max(0, choices.indexOf(security.sort()));
                host.showSortMenu(new AppState.SortMenu(options, current, current));
                yield Effect.NONE;
            }
            case MOVE_UP -> moveSecurity(security, -1);
            case MOVE_DOWN -> moveSecurity(security, 1);
            case PAGE_UP -> moveSecurity(security, -DEFAULT_PAGE_ROWS);
            case PAGE_DOWN -> moveSecurity(security, DEFAULT_PAGE_ROWS);
            case HOME -> moveSecurity(security, -FAR);
            case END -> moveSecurity(security, FAR);
            case REFRESH, REPLY -> {
                long id = host.nextId();
                host.setRepoPopup(security.rereading(id));
                yield new Effect.LoadSecurityAlerts(id, host.state().open().repo(), security.kind(), security.closed());
            }
            // Tab and Shift+Tab move between the kinds of alert, whatever their number
            case NEXT_TAB, PREVIOUS_TAB -> {
                long id = host.nextId();
                RepoPopup.Security switched = security.switched(command == Command.NEXT_TAB ? 1 : -1, id);
                host.setRepoPopup(switched);
                rememberSecurity();
                yield new Effect.LoadSecurityAlerts(id, host.state().open().repo(), switched.kind(), switched.closed());
            }
            case OPEN -> security.selected().map(this::openAlert).orElse(Effect.NONE);
            case OPEN_BROWSER ->
                browse(security.selected()
                        .map(SecurityAlert::url)
                        .filter(url -> !url.isBlank())
                        .orElse(securityUrl(security.kind())));
            // Esc clears the keyword before it closes the popup; opened from the inbox, it goes back there
            case CLOSE_OVERLAY -> {
                if (!security.filter().keyword().isEmpty()) {
                    yield host.setRepoPopup(
                            security.withFilter(security.filter().withKeyword("", false)));
                }
                host.setRepoPopup(Optional.empty());
                yield security.fromInbox() ? host.closeOverlay() : Effect.NONE;
            }
            default -> Effect.NONE;
        };
    }

    /**
     * The keyword of the security popup while it is typed: the letters go to it, Tab completes a qualifier of the kind
     * shown, Backspace erases, a move ends typing and keeps it, Enter reads the alert under the cursor, Esc clears it.
     */
    private Effect securityFilterCommand(RepoPopup.Security security, Command command) {
        ListFilter filter = security.filter();
        return switch (command) {
            case BACKSPACE -> securityKeyword(security, withoutLast(filter.keyword()));
            case COMPLETE ->
                securityKeyword(
                        security, FilterQuery.complete(filter.keyword(), SecurityFilter.qualifiers(security.kind())));
            case CLOSE_OVERLAY -> host.setRepoPopup(security.withFilter(filter.withKeyword("", false)));
            // Ctrl+A marks what the keyword shows, as in the branch picker
            case MARK_ALL -> markAllSecurity(security);
            case MOVE_UP -> moveSecurity(security, -1);
            case MOVE_DOWN -> moveSecurity(security, 1);
            case OPEN -> {
                RepoPopup.Security stopped = security.withFilter(filter.withTyping(false));
                host.setRepoPopup(stopped);
                yield stopped.selected().map(this::openAlert).orElse(Effect.NONE);
            }
            default -> Effect.NONE;
        };
    }

    /** The keyword typed in the security popup is now {@code keyword}: {@code has:fix} looks the fixes up. */
    private Effect securityKeyword(RepoPopup.Security security, String keyword) {
        host.setRepoPopup(security.withFilter(security.filter().withKeyword(keyword, true)));
        return lookUpFixes();
    }

    /**
     * Asks which Dependabot alerts read have a fixing pull request, once the keyword asks it ({@code has:fix}) and some
     * are not known: GitHub's list does not say.
     */
    private Effect lookUpFixes() {
        if (host.state().open() == null
                || !(host.state().open().work().popup().orElse(null) instanceof RepoPopup.Security security)) {
            return Effect.NONE;
        }
        Optional<List<Integer>> unknown = security.unknownFixes();
        if (unknown.isEmpty()) {
            return Effect.NONE;
        }
        long id = host.nextId();
        host.setRepoPopup(security.withFixes(security.fixes().asking(id)));
        return new Effect.LoadAlertFixes(id, host.state().open().repo(), unknown.get());
    }

    /** Which alerts have a fixing pull request, for the lookup that asked. */
    public void onAlertFixes(long requestId, Map<Integer, Boolean> found) {
        Map<String, Boolean> byId = new HashMap<>();
        found.forEach((number, fixed) -> byId.put(String.valueOf(number), fixed));
        host.updateRepoPopup(
                requestId,
                RepoPopup.Security.class,
                popup -> popup.fixes().requestId() == requestId
                        ? popup.withFixes(popup.fixes().answered(byId))
                        : popup);
    }

    /** The lookup failed: has:fix keeps matching nothing it did not know, and the popup says why. */
    public void onAlertFixesFailure(long requestId, String message) {
        host.updateRepoPopup(
                requestId,
                RepoPopup.Security.class,
                popup -> popup.fixes().requestId() == requestId
                        ? popup.withFixes(popup.fixes().failed(message))
                        : popup);
    }

    /**
     * The cursor moved in the security popup: near the end of the alerts read, GitHub's next page is asked, as the
     * other lists grow.
     */
    private Effect moveSecurity(RepoPopup.Security security, int delta) {
        RepoPopup.Security moved = security.moved(delta);
        if (!moved.wantsMore()) {
            return host.setRepoPopup(moved);
        }
        long id = host.nextId();
        host.setRepoPopup(moved.growing(id));
        return new Effect.LoadMoreSecurityAlerts(
                id, moved.kind(), moved.paging().next());
    }

    /**
     * y on an alert: copies what GitHub knows it by, never a secret. A Dependabot alert or an advisory has two: its CVE
     * when it has one, else its GHSA, and y again on the same alert copies the other. A code scanning alert copies its
     * rule's identifier, a secret scanning alert the kind of secret.
     */
    private Effect copyIdentifier(RepoPopup.Security security, SecurityAlert alert) {
        List<String> ids = switch (alert) {
            case DependabotAlert dependabot -> List.of(dependabot.cveId().orElse(""), dependabot.ghsaId());
            case SecurityAdvisory advisory -> List.of(advisory.cveId(), advisory.ghsaId());
            case CodeScanningAlert scanning -> List.of(scanning.ruleId());
            // The kind of secret, never the secret: the alert does not hold it
            case SecretScanningAlert secret -> List.of(secret.secretType());
        };
        List<String> known = ids.stream().filter(id -> !id.isBlank()).toList();
        if (known.isEmpty()) {
            return Effect.NONE;
        }
        int index = known.indexOf(security.choices().copied().orElse(""));
        String chosen = known.get(index < 0 ? 0 : (index + 1) % known.size());
        host.setRepoPopup(security.withChoices(security.choices().withCopied(Optional.of(chosen))));
        return new Effect.Copy(chosen, chosen + " of " + alert.reference());
    }

    /**
     * Space on an alert: marks it for a dismissal of several, or unmarks it. Only an open alert of the three numbered
     * kinds is marked: a note says why another is not.
     */
    private Effect markSecurity(RepoPopup.Security security) {
        Optional<SecurityAlert> alert = security.selected();
        if (alert.isEmpty()) {
            return Effect.NONE;
        }
        if (!(alert.get() instanceof NumberedAlert)) {
            return host.setRepoPopup(
                    security.withNote(Note.refused("An advisory cannot be marked: GitHub does not dismiss it")));
        }
        Set<String> marked = new HashSet<>(security.marked());
        if (!marked.remove(alert.get().id())) {
            if (!alert.get().state().equals("open")) {
                return host.setRepoPopup(security.withNote(Note.refused(
                        alert.get().reference() + " is not open: only open alerts are marked to dismiss")));
            }
            marked.add(alert.get().id());
        }
        return host.setRepoPopup(security.withMarked(marked));
    }

    /** Ctrl+A: marks every open alert the keyword shows, or unmarks them all when every one is marked already. */
    private Effect markAllSecurity(RepoPopup.Security security) {
        List<String> shown = security.rows().stream()
                .filter(NumberedAlert.class::isInstance)
                .filter(alert -> alert.state().equals("open"))
                .map(SecurityAlert::id)
                .toList();
        if (shown.isEmpty()) {
            return Effect.NONE;
        }
        Set<String> marked = new HashSet<>(security.marked());
        if (marked.containsAll(shown)) {
            shown.forEach(marked::remove);
        } else {
            marked.addAll(shown);
        }
        return host.setRepoPopup(security.withMarked(marked));
    }

    /**
     * x on an alert, in the list or on its page: its dismissal starts with the reason GitHub takes for its kind. Only an
     * open alert of the three numbered kinds is dismissed; an advisory is not, and a note says why.
     */
    private Effect proposeDismissal(RepoPopup.Security security) {
        // x with marks dismisses the marked alerts together, from the list
        List<NumberedAlert> marked = security.markedAlerts();
        if (security.page().isEmpty() && !marked.isEmpty()) {
            List<NumberedAlert> open = marked.stream()
                    .filter(alert -> alert.state().equals("open"))
                    .toList();
            if (open.isEmpty()) {
                return Effect.NONE;
            }
            return host.setRepoPopup(security.withDismissal(Optional.of(
                    open.size() == 1
                            ? RepoPopup.Security.Dismissal.of(open.getFirst())
                            : RepoPopup.Security.Dismissal.of(open))));
        }
        Optional<SecurityAlert> shown =
                security.page().map(RepoPopup.Security.AlertPage::alert).or(security::selected);
        if (shown.isEmpty()) {
            return Effect.NONE;
        }
        Optional<NumberedAlert> alert = security.dismissable();
        if (alert.isEmpty()) {
            return host.setRepoPopup(security.withNote(
                    Note.refused("GitHub does not dismiss a security advisory: o opens it on GitHub")));
        }
        // x on a dismissed or resolved alert reopens it; GitHub reopens a fixed one itself
        if (!alert.get().state().equals("open")) {
            if (SecurityClient.reopenable(alert.get())) {
                return host.setRepoPopup(
                        security.withDismissal(Optional.of(RepoPopup.Security.Dismissal.reopening(alert.get()))));
            }
            return host.setRepoPopup(security.withNote(Note.refused(
                    alert.get().reference() + " is " + alert.get().state().replace('_', '-')
                            + ": GitHub reopens it itself if the vulnerability comes back")));
        }
        return host.setRepoPopup(security.withDismissal(Optional.of(RepoPopup.Security.Dismissal.of(alert.get()))));
    }

    /**
     * The dismissal under way: the arrows choose the reason and Enter takes it, then the comment is typed and Enter
     * proposes the dismissal, which Enter alone sends. Esc goes back one step, and from the reason gives up. While
     * GitHub makes it, only q answers.
     */
    private Effect dismissalCommand(
            RepoPopup.Security security, RepoPopup.Security.Dismissal dismissal, Command command) {
        if (dismissal.running()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        return switch (dismissal.step()) {
            // The refusals of a dismissal of several stay listed until Enter or Esc
            case DONE ->
                switch (command) {
                    case QUIT -> Effect.QUIT;
                    case OPEN, CLOSE_OVERLAY -> setDismissal(security, Optional.empty());
                    default -> Effect.NONE;
                };
            case REASON ->
                switch (command) {
                    case QUIT -> Effect.QUIT;
                    case MOVE_UP -> setDismissal(security, Optional.of(dismissal.moved(-1)));
                    case MOVE_DOWN -> setDismissal(security, Optional.of(dismissal.moved(1)));
                    case HOME -> setDismissal(security, Optional.of(dismissal.moved(-FAR)));
                    case END -> setDismissal(security, Optional.of(dismissal.moved(FAR)));
                    case OPEN ->
                        setDismissal(security, Optional.of(dismissal.at(RepoPopup.Security.Dismissal.Step.COMMENT)));
                    case CLOSE_OVERLAY -> setDismissal(security, Optional.empty());
                    default -> Effect.NONE;
                };
            // The keys are text here: q is a letter of the comment
            case COMMENT ->
                switch (command) {
                    case BACKSPACE -> setDismissal(security, Optional.of(dismissal.erased()));
                    case OPEN ->
                        setDismissal(security, Optional.of(dismissal.at(RepoPopup.Security.Dismissal.Step.CONFIRM)));
                    case CLOSE_OVERLAY ->
                        setDismissal(security, Optional.of(dismissal.at(RepoPopup.Security.Dismissal.Step.REASON)));
                    default -> Effect.NONE;
                };
            case CONFIRM ->
                switch (command) {
                    case QUIT -> Effect.QUIT;
                    case OPEN -> {
                        long id = host.nextId();
                        setDismissal(security, Optional.of(dismissal.started(id)));
                        if (dismissal.several()) {
                            yield new Effect.DismissAlerts(
                                    id,
                                    host.state().open().repo(),
                                    dismissal.alerts(),
                                    dismissal.reason(),
                                    dismissal.note());
                        }
                        yield dismissal.reopen()
                                ? new Effect.ReopenAlert(id, host.state().open().repo(), dismissal.alert())
                                : new Effect.DismissAlert(
                                        id,
                                        host.state().open().repo(),
                                        dismissal.alert(),
                                        dismissal.reason(),
                                        dismissal.note());
                    }
                    // A reopening has no step before its confirmation: Esc gives it up
                    case CLOSE_OVERLAY ->
                        dismissal.reopen()
                                ? setDismissal(security, Optional.empty())
                                : setDismissal(
                                        security, Optional.of(dismissal.at(RepoPopup.Security.Dismissal.Step.COMMENT)));
                    default -> Effect.NONE;
                };
            case RUNNING -> Effect.NONE;
        };
    }

    private Effect setDismissal(RepoPopup.Security security, Optional<RepoPopup.Security.Dismissal> dismissal) {
        return host.setRepoPopup(security.withDismissal(dismissal));
    }

    /** The comment of a dismissal, while it is typed. */
    private Optional<RepoPopup.Security> typingDismissal() {
        return host.state()
                .repoPopup()
                .filter(RepoPopup.Security.class::isInstance)
                .map(RepoPopup.Security.class::cast)
                .filter(security -> security.dismissal()
                        .filter(RepoPopup.Security.Dismissal::typing)
                        .isPresent());
    }

    /**
     * GitHub dismissed the alert: the page shows it as GitHub now has it, keeping what its answer leaves out (the places
     * a secret was found, a rule's help), the alerts are read again so it leaves the open ones, and a note says so.
     */
    public Effect onAlertDismissed(long requestId, NumberedAlert dismissed) {
        Optional<RepoPopup.Security> waiting = dismissing(requestId);
        if (waiting.isEmpty()) {
            return Effect.NONE;
        }
        RepoPopup.Security security = waiting.get();
        RepoPopup.Security.Dismissal dismissal = security.dismissal().orElseThrow();
        String words = dismissal.reopen()
                ? "Reopened " + dismissal.alert().reference()
                : "Dismissed " + dismissal.alert().reference() + ": "
                        + dismissal.reason().label() + (dismissal.note().isPresent() ? ", with a comment" : "");
        Optional<RepoPopup.Security.AlertPage> page = security.page()
                .map(open -> open.alert().id().equals(dismissed.id())
                        ? open.withAlert(keptOver(dismissed, open.alert()))
                        : open);
        long id = host.nextId();
        host.setRepoPopup(security.withDismissal(Optional.empty())
                .withPage(page)
                .rereading(id)
                .withNote(new Note(true, words)));
        return new Effect.LoadSecurityAlerts(id, host.state().open().repo(), security.kind(), security.closed());
    }

    /** GitHub refused the dismissal: the confirmation closes, the alert stays as it was, and the note says why. */
    public void onAlertDismissFailure(long requestId, String message) {
        dismissing(requestId)
                .ifPresent(security -> host.setRepoPopup(security.withDismissal(Optional.empty())
                        .withNote(Note.refused(
                                (security.dismissal().orElseThrow().reopen() ? "Not reopened: " : "Not dismissed: ")
                                        + message))));
    }

    /** One alert of several dismissed together answered: the popup counts it, and keeps why GitHub refused it. */
    public void onAlertDismissStep(long requestId, NumberedAlert alert, SecurityClient.Result result) {
        dismissing(requestId)
                .ifPresent(security -> setDismissal(
                        security,
                        security.dismissal()
                                .map(dismissal -> dismissal.counted(
                                        result.failure().map(reason -> alert.reference() + ": " + reason)))));
    }

    /**
     * Every alert of several dismissed together answered: the marks are cleared and the alerts read again. When GitHub
     * refused some, the popup lists them until Esc; otherwise a note says how many were dismissed.
     */
    public Effect onAlertsDismissed(long requestId) {
        Optional<RepoPopup.Security> waiting = dismissing(requestId);
        if (waiting.isEmpty()) {
            return Effect.NONE;
        }
        RepoPopup.Security security = waiting.get();
        RepoPopup.Security.Dismissal dismissal = security.dismissal().orElseThrow();
        int total = dismissal.alerts().size();
        int dismissed = total - dismissal.failures().size();
        long id = host.nextId();
        RepoPopup.Security next = security.withMarked(Set.of()).rereading(id);
        if (dismissal.failures().isEmpty()) {
            host.setRepoPopup(next.withDismissal(Optional.empty())
                    .withNote(new Note(
                            true,
                            "Dismissed " + dismissed + " "
                                    + dismissal.alert().kind().title() + ": "
                                    + dismissal.reason().label())));
        } else {
            host.setRepoPopup(next.withDismissal(Optional.of(dismissal.finished())));
        }
        return new Effect.LoadSecurityAlerts(id, host.state().open().repo(), security.kind(), security.closed());
    }

    /**
     * GitHub reopened the alert: the page shows it open, the alerts are read again, and a note says so. An answer for
     * an earlier reopening is dropped.
     */
    public Effect onAlertReopened(long requestId, NumberedAlert reopened) {
        return onAlertDismissed(requestId, reopened);
    }

    /** GitHub refused to reopen the alert: it stays as it was, and the note says why. */
    public void onAlertReopenFailure(long requestId, String message) {
        onAlertDismissFailure(requestId, message);
    }

    private Optional<RepoPopup.Security> dismissing(long requestId) {
        if (host.state().open() == null) {
            return Optional.empty();
        }
        return host.state()
                .open()
                .work()
                .popup()
                .filter(RepoPopup.Security.class::isInstance)
                .map(RepoPopup.Security.class::cast)
                .filter(security -> security.dismissal()
                        .filter(RepoPopup.Security.Dismissal::running)
                        .filter(dismissal -> dismissal.requestId() == requestId)
                        .isPresent());
    }

    /** The alert GitHub answered with, and what its answer leaves out that the page had read. */
    private static SecurityAlert keptOver(NumberedAlert dismissed, SecurityAlert shown) {
        return switch (dismissed) {
            case SecretScanningAlert secret
            when shown instanceof SecretScanningAlert read ->
                secret.withLocations(read.locations(), read.moreLocations());
            case CodeScanningAlert scanning
            when scanning.description().isBlank() && shown instanceof CodeScanningAlert read ->
                scanning.withDescription(read.description());
            default -> dismissed;
        };
    }

    /** The repository's page on GitHub that lists the alerts of {@code kind}. */
    private String securityUrl(SecurityKind kind) {
        String base = "https://github.com/" + host.state().open().repo().fullName() + "/security";
        return switch (kind) {
            case DEPENDABOT -> base + "/dependabot";
            case CODE_SCANNING -> base + "/code-scanning";
            case SECRET_SCANNING -> base + "/secret-scanning";
            case ADVISORIES -> base + "/advisories";
        };
    }

    /**
     * Enter on an alert: read in full from the list; for a Dependabot alert, the pull request that fixes it is looked
     * for, and a code scanning alert is read alone, since the list leaves out its rule's help, as is a secret scanning
     * alert, for every place its secret was found. An advisory's list holds all of it: nothing is asked.
     */
    private Effect openAlert(SecurityAlert alert) {
        RepoPopup.Security security =
                (RepoPopup.Security) host.state().open().work().popup().orElseThrow();
        long id = host.nextId();
        return switch (alert) {
            case DependabotAlert dependabot -> {
                host.setRepoPopup(security.withPage(Optional.of(RepoPopup.Security.AlertPage.of(alert, id))));
                yield new Effect.LoadFixingPull(id, host.state().open().repo(), dependabot);
            }
            case CodeScanningAlert scanning -> {
                host.setRepoPopup(security.withPage(Optional.of(RepoPopup.Security.AlertPage.reading(alert, id))));
                yield new Effect.LoadSecurityAlert(id, host.state().open().repo(), scanning.kind(), scanning.id());
            }
            case SecretScanningAlert secret -> {
                host.setRepoPopup(security.withPage(Optional.of(RepoPopup.Security.AlertPage.reading(alert, id))));
                yield new Effect.LoadSecurityAlert(id, host.state().open().repo(), secret.kind(), secret.id());
            }
            case SecurityAdvisory _ ->
                host.setRepoPopup(security.withPage(Optional.of(RepoPopup.Security.AlertPage.shown(alert))));
        };
    }

    /**
     * One alert read in full: the arrows scroll its description, Enter opens the pull request that fixes it here, as
     * Enter on a pull request of the list does, or the file a code scanning alert points at, o opens the alert on
     * GitHub, and Esc goes back to the alerts. Enter does nothing on an advisory: its packages are not in the
     * repository, and Enter never opens the browser.
     */
    private Effect alertCommand(RepoPopup.Security security, RepoPopup.Security.AlertPage page, Command command) {
        int visible = SecurityView.alertTextRows(host.height(), page.alert());
        int last = CommentText.layout(
                                alertDescription(page.alert(), AppView.readerTextWidth(host.width())),
                                AppView.readerTextWidth(host.width()),
                                host.state().open().textLinks())
                        .size()
                - visible;
        Optional<Effect> linked = host.linkCommand(
                command,
                visible,
                page.scroll(),
                row -> host.setRepoPopup(security.withPage(Optional.of(page.scrolledTo(row, last)))));
        if (linked.isPresent()) {
            return linked.get();
        }
        OptionalInt moved = scrollStep(command, Math.max(1, visible - 1));
        if (moved.isPresent()) {
            return host.setRepoPopup(
                    security.withPage(Optional.of(page.scrolledTo(page.scroll() + moved.getAsInt(), last))));
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case OPEN ->
                switch (page.alert()) {
                    case DependabotAlert _ -> openFix(security, page);
                    case CodeScanningAlert scanning -> openAlertFile(security, page, scanning);
                    case SecretScanningAlert secret -> openSecretLocation(security, page, secret);
                    case SecurityAdvisory _ -> Effect.NONE;
                };
            case OPEN_BROWSER -> browse(page.alert().url());
            case COPY_SHA -> copyIdentifier(security, page.alert());
            case CLOSE_OVERLAY -> host.setRepoPopup(security.withPage(Optional.empty()));
            default -> Effect.NONE;
        };
    }

    /** The text the page lays out under the alert's facts. */
    static String alertDescription(SecurityAlert alert, int textWidth) {
        return switch (alert) {
            case DependabotAlert dependabot -> withClosureComment(dependabot.closure(), dependabot.description());
            case CodeScanningAlert scanning ->
                withClosureComment(scanning.closure(), scanningDescription(scanning, textWidth));
            case SecretScanningAlert secret -> secretDescription(secret);
            case SecurityAdvisory advisory -> advisoryDescription(advisory);
        };
    }

    /**
     * What an advisory's page reads under its facts: its description, then every vulnerable package and every person it
     * credits, which the facts only begin.
     */
    private static String advisoryDescription(SecurityAdvisory advisory) {
        StringBuilder text = new StringBuilder(advisory.description().strip());
        if (!text.isEmpty()) {
            text.append("\n\n");
        }
        text.append("## Vulnerable packages\n\n");
        if (advisory.vulnerabilities().isEmpty()) {
            text.append("The advisory names no package.\n");
        }
        for (SecurityAdvisory.Vulnerability vulnerability : advisory.vulnerabilities()) {
            text.append("- `")
                    .append(vulnerability.packageLabel().replace("`", "'"))
                    .append("`: vulnerable ")
                    .append(
                            vulnerability.vulnerableRange().isBlank()
                                    ? "range unknown"
                                    : vulnerability.vulnerableRange())
                    .append(", patched ")
                    .append(
                            vulnerability.patchedVersions().isBlank()
                                    ? "in no version yet"
                                    : vulnerability.patchedVersions());
            if (!vulnerability.functions().isEmpty()) {
                text.append(", in ").append(String.join(", ", vulnerability.functions()));
            }
            text.append('\n');
        }
        if (!advisory.cwes().isEmpty()) {
            text.append("\n## Weaknesses\n\n");
            advisory.cwes()
                    .forEach(cwe -> text.append("- ")
                            .append(cwe.id())
                            .append(cwe.name().isBlank() ? "" : ": " + cwe.name())
                            .append('\n'));
        }
        if (!advisory.credits().isEmpty()) {
            text.append("\n## Credits\n\n");
            advisory.credits()
                    .forEach(credit -> text.append("- @")
                            .append(credit.login())
                            .append(creditPart(credit))
                            .append('\n'));
        }
        return text.toString();
    }

    /** A code scanning alert's rule help, under its whole message when the message's fact row cannot show it all. */
    private static String scanningDescription(CodeScanningAlert alert, int textWidth) {
        if (SecurityView.messageFits(alert, textWidth)) {
            return alert.description();
        }
        String help = alert.description().strip();
        return "## Message\n\n" + scanningMessage(alert) + (help.isEmpty() ? "" : "\n\n" + help);
    }

    /**
     * A code scanning alert's message, its links to the alert's related places (CodeQL writes {@code [a value](1)})
     * read as their text: those places are not read.
     */
    static String scanningMessage(CodeScanningAlert alert) {
        return RELATED_PLACE.matcher(alert.instance().message().strip()).replaceAll("$1");
    }

    private static final Pattern RELATED_PLACE = Pattern.compile("\\[([^\\]\\[]*)]\\(\\d+\\)");

    /**
     * The comment a dismissal left, above the alert's own text: the words of the person who dismissed it. A secret
     * scanning alert's resolution comment is never read, since it may repeat the secret.
     */
    private static String withClosureComment(Optional<AlertClosure> closure, String text) {
        return closure.map(AlertClosure::comment)
                .filter(comment -> !comment.isBlank())
                .map(comment -> "## Dismissal comment\n\n" + comment.strip() + "\n\n" + text)
                .orElse(text);
    }

    /** A credit's part and whether they took it, as the advisory's page lists it: {@code  (reporter, accepted)}. */
    private static String creditPart(SecurityAdvisory.Credit credit) {
        List<String> words = new ArrayList<>();
        if (!credit.type().isBlank()) {
            words.add(credit.typeLabel());
        }
        if (!credit.state().isBlank()) {
            words.add(credit.state());
        }
        return words.isEmpty() ? "" : " (" + String.join(", ", words) + ")";
    }

    /**
     * What a secret scanning alert's page reads under its facts: every place its secret was found. Never the secret,
     * which the alert does not hold.
     */
    private static String secretDescription(SecretScanningAlert alert) {
        StringBuilder text = new StringBuilder("## Where it was found\n\n");
        if (alert.locations().isEmpty()) {
            text.append("GitHub names no place.\n");
        }
        for (SecretScanningAlert.Location at : alert.locations()) {
            text.append("- `").append(at.place().replace("`", "'")).append('`');
            if (!at.path().isBlank() && !at.type().equals("commit")) {
                text.append(" (").append(at.typeLabel()).append(')');
            }
            if (!at.commitSha().isBlank()) {
                String commit = Commit.shortSha(at.commitSha());
                text.append(" at commit `").append(commit).append('`');
            }
            if (!at.webUrl().isBlank() && !at.inFile()) {
                text.append(" ").append(at.webUrl());
            }
            text.append('\n');
        }
        if (alert.moreLocations()) {
            text.append("- and more places on GitHub (o)\n");
        }
        text.append("\ngh-luna never shows the secret itself: open the alert on GitHub (o) to see it.\n");
        return text.toString();
    }

    /**
     * Opens the file a code scanning alert points at in the file viewer, at the alert's commit on GitHub and on its
     * first line: Esc there comes back to the alert. Without a commit, the file opens on GitHub at the alert's branch
     * and lines; without a file, a note says so.
     */
    private Effect openAlertFile(
            RepoPopup.Security security, RepoPopup.Security.AlertPage page, CodeScanningAlert alert) {
        Optional<CodeScanningAlert.Instance> location = alert.location();
        if (location.isEmpty()) {
            return host.setRepoPopup(security.withPage(
                    Optional.of(page.withNote(Optional.of(Note.refused("This alert points at no file"))))));
        }
        CodeScanningAlert.Instance at = location.get();
        if (at.commitSha().isBlank()) {
            return browse(at.ref().isBlank() ? alert.url() : blobUrl(at.shortRef(), at));
        }
        return openFileAt(security, at.path(), at.commitSha(), at.startLine());
    }

    /**
     * Opens the first place a secret was found: a file of a commit in the file viewer, at the commit and on its first
     * line, Esc there coming back to the alert; any other place (an issue, a comment, the wiki) on GitHub. The file is
     * the repository's own content, which may show the secret: gh-luna itself never does.
     */
    private Effect openSecretLocation(
            RepoPopup.Security security, RepoPopup.Security.AlertPage page, SecretScanningAlert alert) {
        Optional<SecretScanningAlert.Location> first = alert.firstLocation();
        if (first.isEmpty()) {
            return host.setRepoPopup(security.withPage(
                    Optional.of(page.withNote(Optional.of(Note.refused("GitHub names no place for this secret"))))));
        }
        SecretScanningAlert.Location at = first.get();
        if (!at.inFile()) {
            return browse(at.webUrl().isBlank() ? alert.url() : at.webUrl());
        }
        return openFileAt(security, at.path(), at.commitSha(), at.startLine());
    }

    /**
     * The file an alert points at in the file viewer, at {@code commit} and on {@code line} (from 1), the security
     * popup as its way back.
     */
    private Effect openFileAt(RepoPopup.Security security, String path, String commit, int line) {
        long id = host.nextId();
        RepoPopup.File file = RepoPopup.File.onGitHub(id, path, commit, false)
                .at(Math.max(0, line - 1), AppView.readerRows(host.height()))
                .withBack(Optional.of(security));
        host.setRepoPopup(file);
        return new Effect.ReadRemoteFile(id, host.state().open().repo(), path, commit);
    }

    /** The file of an alert on GitHub at {@code ref}, its lines marked: {@code #L12-L14}. */
    private String blobUrl(String ref, CodeScanningAlert.Instance at) {
        String lines = at.startLine() <= 0
                ? ""
                : "#L" + at.startLine() + (at.endLine() > at.startLine() ? "-L" + at.endLine() : "");
        return "https://github.com/" + host.state().open().repo().fullName() + "/blob/" + ref + "/" + at.path() + lines;
    }

    /**
     * Opens the fixing pull request on its own screen, the security popup kept under it: Esc on the pull request comes
     * back to the alert. Without one, a note says why.
     */
    private Effect openFix(RepoPopup.Security security, RepoPopup.Security.AlertPage page) {
        Optional<FixingPull.Pull> pull = page.fix().flatMap(FixingPull::pull);
        if (pull.isPresent()) {
            return host.openPull(pull.get().number());
        }
        String text;
        if (!page.fixable()) {
            text = "This alert has no pull request to open";
        } else if (page.lookingForFix()) {
            text = "Still looking for the pull request that fixes it";
        } else if (page.fixFailure().isPresent()) {
            text = "Cannot look for the pull request that fixes it: "
                    + page.fixFailure().get();
        } else {
            text = page.fix()
                    .flatMap(FixingPull::error)
                    .map(error -> "Dependabot opened no pull request: " + error)
                    .orElse("Dependabot has no pull request for this alert");
        }
        return host.setRepoPopup(security.withPage(Optional.of(page.withNote(Optional.of(Note.refused(text))))));
    }

    /** The alerts of the security popup, for the read that asked for them. */
    public Effect onSecurityAlerts(long requestId, SecurityClient.Listed listed) {
        host.updateRepoPopup(
                requestId,
                RepoPopup.Security.class,
                popup -> popup.requestId() == requestId
                        ? popup.withAlerts(listed).listedFine()
                        : popup);
        rememberSecurity();
        Effect fixes = lookUpFixes();
        Effect target = openTarget();
        return Effect.all(fixes, target);
    }

    /** The next page of alerts, for the read that asked for it: it joins the alerts read. */
    public Effect onMoreSecurityAlerts(long requestId, SecurityClient.Listed listed) {
        host.updateRepoPopup(requestId, RepoPopup.Security.class, popup -> popup.grown(requestId, listed));
        return lookUpFixes();
    }

    /** The next page could not be read: the alerts read stay, and the last row says why. */
    public void onMoreSecurityAlertsFailure(long requestId, String message) {
        host.updateRepoPopup(requestId, RepoPopup.Security.class, popup -> popup.growFailed(requestId, message));
    }

    /** The alerts could not be read: the reason shows, under the alerts of an earlier read when there were some. */
    public void onSecurityAlertsFailure(long requestId, String message) {
        host.updateRepoPopup(
                requestId,
                RepoPopup.Security.class,
                popup -> popup.requestId() == requestId ? popup.refusedKind().withFailure(message) : popup);
        rememberSecurity();
    }

    /** The alert on the page read alone, for the read that asked for it, or the one a notification names. */
    public Effect onSecurityAlert(long requestId, SecurityAlert alert) {
        if (host.state().open() != null
                && host.state().open().work().popup().orElse(null) instanceof RepoPopup.Security security
                && security.page().isEmpty()
                && security.choices()
                        .opened()
                        .filter(opened -> opened.readRequestId() == requestId)
                        .isPresent()) {
            host.setRepoPopup(
                    security.withOpened(security.choices().opened().map(RepoPopup.Security.Opened::leftAlert)));
            // A Dependabot alert's page looks for its fix; the others were read whole just now
            if (alert instanceof DependabotAlert) {
                return openAlert(alert);
            }
            RepoPopup.Security shown =
                    (RepoPopup.Security) host.state().open().work().popup().orElseThrow();
            return host.setRepoPopup(shown.withPage(Optional.of(RepoPopup.Security.AlertPage.shown(alert))));
        }
        onPageAlert(requestId, alert);
        return Effect.NONE;
    }

    private void onPageAlert(long requestId, SecurityAlert alert) {
        host.updateRepoPopup(
                requestId,
                RepoPopup.Security.class,
                popup -> popup.withPage(
                        popup.page().map(page -> page.readRequestId() == requestId ? page.withAlert(alert) : page)));
    }

    /** The alert could not be read alone: the page keeps what the list said, and its note says why. */
    public void onSecurityAlertFailure(long requestId, String message) {
        if (host.state().open() != null
                && host.state().open().work().popup().orElse(null) instanceof RepoPopup.Security security
                && security.choices()
                        .opened()
                        .filter(opened -> opened.readRequestId() == requestId)
                        .isPresent()) {
            host.setRepoPopup(security.withOpened(security.choices().opened().map(RepoPopup.Security.Opened::leftAlert))
                    .withNote(Note.refused("Cannot read the alert the notification names: " + message)));
            return;
        }
        host.updateRepoPopup(
                requestId,
                RepoPopup.Security.class,
                popup -> popup.withPage(popup.page()
                        .map(page -> page.readRequestId() == requestId ? page.withReadFailure(message) : page)));
    }

    /** The pull request that fixes the alert on the page, for the search that asked for it. */
    public void onFixingPull(long requestId, FixingPull fix) {
        updateAlertPage(requestId, page -> page.withFix(fix));
    }

    public void onFixingPullFailure(long requestId, String message) {
        updateAlertPage(requestId, page -> page.withFixFailure(message));
    }

    private void updateAlertPage(long requestId, UnaryOperator<RepoPopup.Security.AlertPage> change) {
        host.updateRepoPopup(
                requestId,
                RepoPopup.Security.class,
                popup -> popup.withPage(
                        popup.page().map(page -> page.fixRequestId() == requestId ? change.apply(page) : page)));
    }

    /**
     * The alert a notification names, once the list is read: its page, the cursor on it. One the first page does not
     * hold (an older or a closed one) is read alone.
     */
    private Effect openTarget() {
        if (host.state().open() == null
                || !(host.state().open().work().popup().orElse(null) instanceof RepoPopup.Security security)
                || security.page().isPresent()) {
            return Effect.NONE;
        }
        Optional<RepoPopup.Security.Opened> opened = security.choices().opened();
        if (opened.isEmpty()
                || opened.get().alert().isEmpty()
                || opened.get().readRequestId() != 0
                || security.alerts().isEmpty()) {
            return Effect.NONE;
        }
        String alertId = opened.get().alert().get();
        Optional<RepoPopup.Security> on = security.on(alertId);
        if (on.isPresent()) {
            host.setRepoPopup(on.get().withOpened(opened.map(RepoPopup.Security.Opened::leftAlert)));
            return on.get().selected().map(this::openAlert).orElse(Effect.NONE);
        }
        long id = host.nextId();
        host.setRepoPopup(security.withOpened(
                Optional.of(new RepoPopup.Security.Opened(opened.get().alert(), id))));
        return new Effect.LoadSecurityAlert(id, host.state().open().repo(), security.kind(), alertId);
    }

    /**
     * A character typed in the popup: it goes to the comment of a dismissal, or to the keyword of the kind shown. Empty
     * when neither is typed.
     */
    Optional<Effect> type(String text) {
        Optional<RepoPopup.Security> dismissing = typingDismissal();
        if (dismissing.isPresent()) {
            return Optional.of(setDismissal(
                    dismissing.get(), dismissing.get().dismissal().map(dismissal -> dismissal.typed(text))));
        }
        if (host.state().repoPopup().orElse(null) instanceof RepoPopup.Security security && security.typing()) {
            return Optional.of(securityKeyword(security, security.filter().keyword() + text));
        }
        return Optional.empty();
    }

    /**
     * The popup over {@code repo}, just opened from the inbox, on the kind a notification is about: once the list is
     * read, {@link #onSecurityAlerts} opens the alert it names.
     */
    Effect openThread(RepoRef repo, Notification.AlertLink link) {
        long id = host.nextId();
        RepoPopup.Security security = RepoPopup.Security.loading(
                        link.kind(), id, RepoPopup.Security.Choices.NONE.over(Section.OVERVIEW))
                .withOpened(Optional.of(new RepoPopup.Security.Opened(link.id(), 0)));
        if (link.id().isEmpty()) {
            security = security.withNote(Note.refused("The notification names no alert: here are the "
                    + link.kind().title()));
        }
        host.setRepoPopup(security);
        return new Effect.LoadSecurityAlerts(id, repo, link.kind());
    }
}
