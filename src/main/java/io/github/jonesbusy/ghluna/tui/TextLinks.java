package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.IssueClient;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The list J opens over a text of the repository screen: the issues and pull requests it links to, each once, in reading
 * order. The references are known from the text, so the rows show at once; GitHub is asked their kind, title and state
 * {@link IssueClient#MENTIONS_LIMIT} at a time, the next batch as the cursor nears the rows not asked yet. It holds only
 * in its {@code place}, as a {@link ChosenLink} does.
 *
 * @param place the text it lists the links of: a {@link LinkedText#place}, or {@link #readerPlace} for the comment popup
 * @param title what the popup's title names: the release, the file, the comment
 * @param rows one per item, in reading order
 * @param cursor the row Enter opens
 * @param requestId the read whose answer fills the rows, 0 when none is on its way
 * @param asked how many rows, from the first, GitHub was asked about or needs not be
 * @param failure why the last read failed: the rows it was for stay without a title
 */
public record TextLinks(
        String place, String title, List<Row> rows, int cursor, long requestId, int asked, Optional<String> failure) {

    /** How close to the rows not asked yet the cursor comes before they are asked. */
    static final int AHEAD = 10;

    /**
     * One item the text links to.
     *
     * @param reference its repository and number
     * @param url the link the text has to it, which o opens until GitHub gives the item's own
     * @param item what GitHub said it is, empty until it answers, or when it does not know it
     */
    record Row(ItemRef reference, String url, Optional<Linked> item, Optional<Destination> destination) {
        Row(ItemRef reference, String url, Optional<Linked> item) {
            this(reference, url, item, Optional.empty());
        }

        String label(RepoRef open) {
            if (destination.isPresent()) {
                Destination target = destination.get();
                if (target.runId() > 0) return target.repo().fullName() + " run " + target.runId();
                if (target.file().isPresent())
                    return target.repo().fullName() + "/" + target.file().get()
                            + target.focus().map(f -> "#" + f).orElse("");
                if (target.sha().isPresent())
                    return target.repo().fullName() + "@"
                            + Commit.shortSha(target.sha().get())
                            + target.focus().map(f -> "#" + f).orElse("");
                return target.repo().fullName()
                        + (target.discussion() == 0 ? "" : " discussion #" + target.discussion());
            }
            if (person()) return "mentions  @" + url.substring(url.lastIndexOf("/") + 1);
            return (reference.repo().equals(open) ? "" : reference.repo().fullName()) + "#" + reference.number();
        }

        boolean person() {
            return reference == null && destination().isEmpty();
        }

        String link() {
            return item.map(Linked::url).filter(value -> !value.isBlank()).orElse(url);
        }
    }

    record Destination(
            RepoRef repo,
            int discussion,
            Optional<String> focus,
            Optional<String> file,
            Optional<String> sha,
            long runId) {
        Destination(RepoRef repo, int discussion, Optional<String> focus) {
            this(repo, discussion, focus, Optional.empty(), Optional.empty(), 0);
        }

        private static final Pattern CODE_LINK = Pattern.compile(
                "https://github[.]com/([^/?#]+/[^/?#]+)/(?:blob/([^/?#]+/[^?#]+)|(?:pull/[0-9]+/commits|commit)/([a-fA-F0-9]{7,40})/?)(?:[?][^#]*)?(?:#(.+))?");

        private static final Pattern RUN_LINK = Pattern.compile(
                "https://github[.]com/([^/?#]+/[^/?#]+)/actions/runs/([1-9][0-9]{0,18})(?:/job/[1-9][0-9]*)?/?(?:[?#]\\S*)?");

        static Optional<Destination> directLink(String url) {
            var run = RUN_LINK.matcher(url);
            if (run.matches()) {
                try {
                    long id = Long.parseLong(run.group(2));
                    return RepoRef.parse(run.group(1))
                            .map(repo ->
                                    new Destination(repo, 0, Optional.empty(), Optional.empty(), Optional.empty(), id));
                } catch (NumberFormatException overflow) {
                    return Optional.empty();
                }
            }
            var match = CODE_LINK.matcher(url);
            if (!match.matches()) return Optional.empty();
            try {
                var file = Optional.ofNullable(match.group(2)).map(Destination::decode);
                if (file.isPresent()
                        && Arrays.stream(file.get().split("/", -1))
                                .anyMatch(s -> s.isBlank()
                                        || s.equals(".")
                                        || s.equals("..")
                                        || s.chars().anyMatch(Character::isISOControl))) return Optional.empty();
                var focus = Optional.ofNullable(match.group(4)).map(Destination::decode);
                if (focus.stream().anyMatch(f -> f.chars().anyMatch(Character::isISOControl))) return Optional.empty();
                return RepoRef.parse(match.group(1))
                        .map(repo -> new Destination(
                                repo,
                                0,
                                focus,
                                file,
                                Optional.ofNullable(match.group(3)).map(s -> s.toLowerCase(Locale.ROOT)),
                                0));
            } catch (IllegalArgumentException malformed) {
                return Optional.empty();
            }
        }

        private static String decode(String value) {
            return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
        }

        boolean direct() {
            return runId > 0 || file.isPresent() || sha.isPresent();
        }

        Destination(RepoRef repo, int discussion) {
            this(repo, discussion, Optional.empty());
        }

        static Optional<String> anchor(String url) {
            int hash = url.indexOf('#');
            return hash < 0
                    ? Optional.empty()
                    : Optional.of(url.substring(hash + 1))
                            .filter(value -> value.matches("discussioncomment-[1-9][0-9]*"));
        }

        private static final Pattern PAGE = Pattern.compile(
                "https://github\\.com/([^/?#]+/[^/?#]+)(?:/discussions/([1-9][0-9]{0,8}))?/?(?:[?#]\\S*)?");

        static Optional<Destination> parse(String url) {
            var match = PAGE.matcher(url);
            if (!match.matches()) return Optional.empty();
            return RepoRef.parse(match.group(1))
                    .map(repo -> new Destination(
                            repo, match.group(2) == null ? 0 : Integer.parseInt(match.group(2)), anchor(url)));
        }
    }

    public TextLinks {
        rows = List.copyOf(rows);
    }

    /**
     * The list of the links in {@code links}, each issue or pull request once, without {@code shown} (the item on
     * screen), and already filled with what {@code known} says of them.
     */
    static TextLinks of(
            String place,
            String title,
            List<CommentText.Link> links,
            RepoRef open,
            Optional<ItemRef> shown,
            List<Linked> known) {
        Map<String, Linked> byKey = new HashMap<>();
        known.forEach(item -> byKey.putIfAbsent(key(item.repo(), item.number()), item));
        Set<String> seen = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        for (CommentText.Link link : links) {
            if (!link.mention()
                    && (place.startsWith("discussion:") || link.target().contains("/discussions/"))) {
                var destination = Destination.parse(link.target());
                if (destination.isPresent()) {
                    var target = destination.get();
                    if (seen.add(key(target.repo(), target.discussion())))
                        rows.add(new Row(null, link.target(), Optional.empty(), destination));
                    continue;
                }
            }
            Optional<ItemRef> reference = CommentText.numbered(link.target())
                    .flatMap(numbered -> RepoRef.parse(numbered.repo())
                            .map(repo -> new ItemRef(
                                    repo.fullName().equalsIgnoreCase(open.fullName()) ? open : repo,
                                    numbered.number())));
            if (reference.isEmpty() || shown.filter(reference.get()::equals).isPresent()) {
                continue;
            }
            String key = key(reference.get().repo(), reference.get().number());
            if (seen.add(key)) {
                rows.add(new Row(reference.get(), link.target(), Optional.ofNullable(byKey.get(key))));
            }
        }
        rows.addAll(pagesAndPeople(links, place.startsWith("comment:"), !place.startsWith("agent:")));
        return new TextLinks(place, title, rows, 0, 0, 0, Optional.empty());
    }

    static List<Row> pagesAndPeople(List<CommentText.Link> links, boolean includePages) {
        return pagesAndPeople(links, includePages, true);
    }

    private static List<Row> pagesAndPeople(List<CommentText.Link> links, boolean includePages, boolean includeCode) {
        Set<String> seen = new HashSet<>();
        Set<Destination> destinations = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        if (includePages || includeCode) {
            for (var link : links) {
                if (link.mention()) continue;
                var destination = Destination.directLink(link.target())
                        .or(() -> includePages ? Destination.parse(link.target()) : Optional.empty());
                if (destination.isEmpty() || destination.get().discussion() != 0) continue;
                var target = destination.get();
                if (destinations.add(target)) rows.add(new Row(null, link.target(), Optional.empty(), destination));
            }
        }
        for (var link : links)
            if (link.mention() && seen.add("@" + link.login().toLowerCase(Locale.ROOT)))
                rows.add(new Row(null, link.target(), Optional.empty()));
        return List.copyOf(rows);
    }

    static String discussionPlace(DiscussionScreen screen) {
        return "discussion:" + screen.number() + ":"
                + screen.selected().map(DiscussionScreen.Entry::id).orElse("");
    }

    static TextLinks discussion(DiscussionScreen screen, List<CommentText.Link> links, RepoRef repo) {
        return of(
                discussionPlace(screen),
                "discussion #" + screen.number(),
                links,
                repo,
                Optional.of(new ItemRef(repo, screen.number())),
                List.of());
    }

    /** The list over the text on screen, while that text is the one it was opened on. */
    static Optional<TextLinks> shown(AppState state, int width) {
        AppState.OpenRepo open = state.open();
        if (state.screen() != AppState.Screen.REPOSITORY
                || open == null
                || open.work().textLinks().isEmpty()) {
            return Optional.empty();
        }
        if (open.work().discussion().isPresent()) {
            return open.work()
                    .textLinks()
                    .filter(list -> list.place()
                            .equals(discussionPlace(open.work().discussion().get())));
        }
        Optional<String> place = state.reader().isPresent()
                ? open.work()
                        .detail()
                        .map(detail -> readerPlace(
                                open.repo(), detail.number(), state.reader().get()))
                : LinkedText.of(state, width).map(LinkedText::place);
        return open.work()
                .textLinks()
                .filter(list -> place.filter(list.place()::equals).isPresent());
    }

    /** What the popup's title calls the text on screen with links: the release, the alert, the file or the README. */
    static String name(AppState state) {
        if (state.reader().isPresent()) {
            return state.reader().get().description()
                    ? "the description"
                    : state.reader().get().comment().author() + "'s comment";
        }
        return switch (state.repoPopup().orElse(null)) {
            case RepoPopup.ReleasePage page -> page.release().tag();
            case SecurityPopup security
            when security.page().isPresent() -> security.page().get().alert().reference();
            case RepoPopup.File file -> file.path().substring(file.path().lastIndexOf('/') + 1);
            case null, default -> "the README";
        };
    }

    /** The place of the comment popup's text: the item and the comment, or its description. */
    static String readerPlace(RepoRef repo, int number, AppState.Reader reader) {
        return "comment:" + repo.fullName() + "#" + number + ":"
                + (reader.description()
                        ? "description"
                        : reader.comment().id() + ":" + reader.comment().createdAt());
    }

    private static String key(RepoRef repo, int number) {
        return repo.fullName().toLowerCase(Locale.ROOT) + "#" + number;
    }

    Optional<Row> chosen() {
        return rows.isEmpty()
                ? Optional.empty()
                : Optional.of(rows.get(Math.min(Math.max(cursor, 0), rows.size() - 1)));
    }

    TextLinks moved(int delta) {
        int last = Math.max(0, rows.size() - 1);
        return new TextLinks(
                place,
                title,
                rows,
                (int) Math.min(Math.max((long) cursor + delta, 0), last),
                requestId,
                asked,
                failure);
    }

    /**
     * The references GitHub is to be asked about next: the rows past {@link #asked} without an item, at most {@link
     * IssueClient#MENTIONS_LIMIT}, once the cursor is within {@link #AHEAD} rows of them and no read is on its way.
     */
    List<ItemRef> wanted() {
        if (requestId != 0 || asked >= rows.size() || cursor < asked - AHEAD) {
            return List.of();
        }
        return rows.subList(asked, rows.size()).stream()
                .filter(row -> row.reference() != null && row.item().isEmpty())
                .map(Row::reference)
                .limit(IssueClient.MENTIONS_LIMIT)
                .toList();
    }

    /** The read {@code id} asks about {@code references}, the first of the rows {@link #wanted} names. */
    TextLinks asking(long id, List<ItemRef> references) {
        int next = asked;
        int count = 0;
        while (next < rows.size() && count < references.size()) {
            if (rows.get(next).reference() != null && rows.get(next).item().isEmpty()) {
                count++;
            }
            next++;
        }
        // The rows past the last one asked that GitHub needs not be asked about count as asked too
        while (next < rows.size()
                && (rows.get(next).reference() == null || rows.get(next).item().isPresent())) {
            next++;
        }
        return new TextLinks(place, title, rows, cursor, id, next, failure);
    }

    /** GitHub's answer to {@code id}: each row it names gets its item, in place, so no row moves under the cursor. */
    TextLinks answered(long id, List<Linked> items) {
        if (id != requestId) {
            return this;
        }
        Map<String, Linked> byKey = new HashMap<>();
        items.forEach(item -> byKey.putIfAbsent(key(item.repo(), item.number()), item));
        List<Row> filled = rows.stream()
                .map(row -> row.reference() == null || row.item().isPresent()
                        ? row
                        : new Row(
                                row.reference(),
                                row.url(),
                                Optional.ofNullable(byKey.get(key(
                                        row.reference().repo(), row.reference().number())))))
                .toList();
        return new TextLinks(place, title, filled, cursor, 0, asked, Optional.empty());
    }

    /** The read {@code id} failed: the rows stay as they are, with the reason. */
    TextLinks failed(long id, String message) {
        String reason = message == null || message.isBlank() ? "GitHub did not answer" : message;
        return id != requestId ? this : new TextLinks(place, title, rows, cursor, 0, asked, Optional.of(reason));
    }
}
