package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.CloneFiles;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The files of a branch on GitHub, for a repository that is not cloned: its tree, one file's text, its README and the
 * blame of a file; and the files GitHub's code search finds. Read-only: it makes no change.
 */
@Singleton
public class ContentClient {

    private final GitHubHttp http;

    @Inject
    public ContentClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    ContentClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /**
     * Folders read one by one at most, to complete a tree GitHub cut short: a repository may hold thousands, and
     * GitHub allows 5,000 requests an hour.
     */
    static final int FOLDER_CALLS = 100;

    /** How much of the branch a {@link Tree} holds. */
    public enum Extent {
        /** The rest is being read: another tree follows. */
        READING,
        WHOLE,
        /** GitHub cut the tree short, and it takes more than {@link #FOLDER_CALLS} calls to complete it. */
        CUT,
        /** A call failed on the way: another read may give the rest. */
        UNFINISHED;

        /** Whether reading the same commit again would give nothing more. */
        public boolean settled() {
            return this == WHOLE || this == CUT;
        }
    }

    /**
     * The files of a branch at one commit.
     *
     * @param commit the sha the files were read at, so that a file opened later is the one listed
     * @param paths the path of each file, folders between names with {@code /}
     * @param folders folders to show although their files may not be known yet
     */
    public record Tree(String commit, List<String> paths, List<String> folders, Extent extent) {

        public Tree {
            paths = List.copyOf(paths);
            folders = List.copyOf(folders);
        }

        public Tree(String commit, List<String> paths, boolean truncated) {
            this(commit, paths, List.of(), truncated ? Extent.CUT : Extent.WHOLE);
        }

        private Tree unfinished() {
            return new Tree(commit, paths, folders, Extent.UNFINISHED);
        }
    }

    /** What {@link #read} finds, as it comes, from several threads. */
    public interface Answers {

        /** The tree so far. One whose extent is {@link Extent#READING} is followed by a fuller one. */
        void tree(Tree tree);

        void treeFailure(Exception failure);

        /** The README of the commit of the last tree given, or empty when there is none. */
        void readme(Optional<Readme> readme);

        void readmeFailure(Exception failure);
    }

    private record Head(String commit, String tree) {}

    private record Folder(String path, String sha) {}

    /** The files and folders of one tree answer, their paths from the root of the repository. */
    private record Listing(List<String> files, List<Folder> folders, boolean truncated) {}

    /** The README GitHub shows on the repository's page: its path and its Markdown. */
    public record Readme(String path, String text) {}

    /**
     * Blocking. The files of {@code ref}, a branch or a tag, or of the default branch when empty, and the README beside
     * them.
     *
     * @param known the commit of the tree already on screen: when it is still the last one, only the README is read
     * @param blank whether no file is on screen yet: the root then comes first, and a tree cut short before it is
     *     completed. Otherwise only the last tree is given, so that the one on screen never shrinks
     */
    public void read(RepoRef repo, Optional<String> ref, Optional<String> known, boolean blank, Answers answers) {
        Head head;
        try {
            head = head(repo, ref);
        } catch (IOException | RuntimeException failure) {
            answers.treeFailure(failure);
            return;
        }
        try (ExecutorService calls = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Optional<Readme>> readme = calls.submit(() -> readme(repo, head.commit()));
            if (known.filter(head.commit()::equals).isPresent()) {
                giveReadme(readme, answers);
                return;
            }
            Future<Listing> all = calls.submit(() -> listing(repo, new Folder("", head.tree()), true));
            Optional<Tree> root = blank ? root(repo, head) : Optional.empty();
            root.ifPresent(tree -> {
                answers.tree(tree);
                // After the root, which names the commit the README opens at
                calls.submit(() -> giveReadme(readme, answers));
            });
            giveTree(repo, head, all, root, blank, answers);
            if (root.isEmpty()) {
                giveReadme(readme, answers);
            }
        }
    }

    /** The files and folders at the root, or empty when they could not be read: the whole tree says why. */
    private Optional<Tree> root(RepoRef repo, Head head) {
        try {
            Listing listing = listing(repo, new Folder("", head.tree()), false);
            List<String> folders = listing.folders().stream().map(Folder::path).toList();
            return Optional.of(new Tree(head.commit(), listing.files(), folders, Extent.READING));
        } catch (IOException | RuntimeException failure) {
            return Optional.empty();
        }
    }

    private void giveTree(
            RepoRef repo, Head head, Future<Listing> all, Optional<Tree> root, boolean blank, Answers answers) {
        Listing listing;
        try {
            listing = GitHubHttp.join(all);
        } catch (IOException | RuntimeException failure) {
            root.ifPresentOrElse(tree -> answers.tree(tree.unfinished()), () -> answers.treeFailure(failure));
            return;
        }
        if (!listing.truncated()) {
            answers.tree(new Tree(head.commit(), listing.files(), false));
            return;
        }
        List<String> folders = root.map(Tree::folders).orElse(List.of());
        Tree cut = new Tree(head.commit(), listing.files(), folders, Extent.READING);
        if (blank) {
            answers.tree(cut);
        }
        Tree last;
        try {
            last = completed(repo, head, listing.files());
        } catch (IOException | RuntimeException failure) {
            last = cut.unfinished();
        }
        answers.tree(last);
    }

    private static void giveReadme(Future<Optional<Readme>> readme, Answers answers) {
        Optional<Readme> found;
        try {
            found = GitHubHttp.join(readme);
        } catch (IOException | RuntimeException failure) {
            answers.readmeFailure(failure);
            return;
        }
        answers.readme(found);
    }

    /** The ref is read as a commit: GitHub's tree call takes a sha, and a name with a {@code /} is safest as a query. */
    private Head head(RepoRef repo, Optional<String> ref) throws IOException {
        return findHead(repo, ref).orElseThrow(() -> new IOException("No branch or tag named " + ref.orElse("HEAD")));
    }

    public record Blob(String path, String commit, String text) {}

    /** A slash may belong to the branch. Only a missing ref warrants extending it by another segment. */
    public Blob blob(RepoRef repo, String target) throws IOException {
        for (int slash = target.indexOf('/'); slash > 0; slash = target.indexOf('/', slash + 1)) {
            String ref = target.substring(0, slash);
            if (ref.length() > 1024) break;
            var found = findHead(repo, Optional.of(ref));
            if (found.isEmpty()) continue;
            String sha = found.get().commit();
            if (!sha.matches("[0-9a-fA-F]{40}")) throw new IOException("Invalid commit for " + ref);
            String path = target.substring(slash + 1);
            return new Blob(path, sha, file(repo, path, sha));
        }
        throw new IOException("No branch or tag found for " + target);
    }

    private Optional<Head> findHead(RepoRef repo, Optional<String> ref) throws IOException {
        String path = "/repos/" + repo.fullName() + "/commits?per_page=1"
                + ref.map(name -> "&sha=" + URLEncoder.encode(name, StandardCharsets.UTF_8))
                        .orElse("");
        GitHubHttp.Response response = get(path);
        if (response.status() == 409) {
            throw new IOException("The repository is empty: it has no files yet");
        }
        if (ref.isPresent() && (response.status() == 404 || response.status() == 422)) {
            return Optional.empty();
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode last = response.json().path(0);
        String commit = text(last, "sha");
        String tree = text(last.path("commit").path("tree"), "sha");
        if (commit.isEmpty() || tree.isEmpty()) {
            throw new IOException("GitHub gave no commit for " + ref.orElse("the default branch"));
        }
        return Optional.of(new Head(commit, tree));
    }

    /** One tree call: what {@code folder} holds itself, or with everything under it when {@code recursive}. */
    private Listing listing(RepoRef repo, Folder folder, boolean recursive) throws IOException {
        JsonNode answer = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/git/trees/" + folder.sha() + (recursive ? "?recursive=1" : ""),
                Optional.empty());
        String prefix = folder.path().isEmpty() ? "" : folder.path() + "/";
        List<String> files = new ArrayList<>();
        List<Folder> folders = new ArrayList<>();
        answer.path("tree").forEach(entry -> {
            String path = text(entry, "path");
            if (path.isEmpty()) {
                return;
            }
            switch (text(entry, "type")) {
                case "blob" -> files.add(prefix + path);
                case "tree" -> folders.add(new Folder(prefix + path, text(entry, "sha")));
                default -> {
                    // A submodule: nothing to show
                }
            }
        });
        return new Listing(files, folders, answer.path("truncated").asBoolean(false));
    }

    /**
     * The tree GitHub cut short to {@code known}, completed folder by folder: the top-level ones side by side, then
     * those under a folder that is cut short in turn, as long as {@link #FOLDER_CALLS} allows a whole level. GitHub does
     * not document which entries it leaves out, so no folder is taken as complete.
     */
    private Tree completed(RepoRef repo, Head head, List<String> known) throws IOException {
        Set<String> files = new LinkedHashSet<>(known);
        List<Folder> cut = List.of(new Folder("", head.tree()));
        int calls = FOLDER_CALLS;
        while (!cut.isEmpty()) {
            if (cut.size() > calls) {
                return new Tree(head.commit(), List.copyOf(files), true);
            }
            calls -= cut.size();
            List<Folder> level = new ArrayList<>();
            boolean missing = false;
            for (Listing listing : listings(repo, cut, false)) {
                files.addAll(listing.files());
                level.addAll(listing.folders());
                missing |= listing.truncated();
            }
            if (missing || level.size() > calls) {
                return new Tree(head.commit(), List.copyOf(files), true);
            }
            calls -= level.size();
            List<Listing> read = listings(repo, level, true);
            cut = new ArrayList<>();
            for (int index = 0; index < read.size(); index++) {
                files.addAll(read.get(index).files());
                if (read.get(index).truncated()) {
                    cut.add(level.get(index));
                }
            }
        }
        return new Tree(head.commit(), List.copyOf(files), false);
    }

    /** The listing of each folder, in order, read side by side. */
    private List<Listing> listings(RepoRef repo, List<Folder> folders, boolean recursive) throws IOException {
        Semaphore slots = new Semaphore(GitHubHttp.MAX_CONCURRENT);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Listing>> asked = folders.stream()
                    .map(folder -> pool.submit(() -> GitHubHttp.limited(slots, () -> listing(repo, folder, recursive))))
                    .toList();
            return GitHubHttp.joinAll(pool, asked);
        }
    }

    /**
     * Blocking. The text of {@code path} at {@code commit}. Refused, as a clone's file is, when it is larger than
     * {@link CloneFiles#MAX_BYTES} or not UTF-8 text, and when it is a link or a submodule.
     */
    public String file(RepoRef repo, String path, String commit) throws IOException {
        String url = "/repos/" + repo.fullName() + "/contents/" + GitHubHttp.segments(path) + "?ref=" + commit;
        GitHubHttp.Response response = get(url);
        if (response.status() == 404) {
            throw new IOException(path + " is not on GitHub at this commit");
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, url);
        }
        JsonNode node = response.json();
        if (node.isArray()) {
            throw new IOException(path + " is a folder");
        }
        return switch (text(node, "type")) {
            case "file" -> decoded(node);
            case "symlink" -> throw new IOException("A link to " + text(node, "target") + ": nothing to show");
            case "submodule" -> throw new IOException("A submodule: nothing to show");
            default -> throw new IOException(path + " is not a file");
        };
    }

    /** Blocking. The README of the repository at {@code commit}, or empty when it has none. */
    private Optional<Readme> readme(RepoRef repo, String commit) throws IOException {
        String url = "/repos/" + repo.fullName() + "/readme?ref=" + commit;
        GitHubHttp.Response response = get(url);
        if (response.status() == 404) {
            return Optional.empty();
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, url);
        }
        JsonNode node = response.json();
        return Optional.of(new Readme(text(node, "path"), decoded(node)));
    }

    /**
     * Blocking. Who last changed each line of {@code path} at {@code commit}. Only GraphQL has a blame: REST has none.
     */
    public Blame blame(RepoRef repo, String path, String commit) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("oid", commit);
        variables.put("path", path);
        JsonNode reply = http.graphql("""
                query($owner: String!, $name: String!, $oid: GitObjectID!, $path: String!) {
                  repository(owner: $owner, name: $name) {
                    object(oid: $oid) {
                      ... on Commit {
                        blame(path: $path) {
                          ranges {
                            startingLine
                            endingLine
                            commit { oid messageHeadline authoredDate author { name user { login } } }
                          }
                        }
                      }
                    }
                  }
                }
                """, variables, "GitHub gave no blame for " + path);
        JsonNode blame = reply.path("data").path("repository").path("object").path("blame");
        if (!blame.path("ranges").isArray()) {
            throw new IOException("GitHub gave no blame for " + path);
        }
        List<Blame.Range> ranges = new ArrayList<>();
        blame.path("ranges").forEach(range -> {
            JsonNode node = range.path("commit");
            JsonNode author = node.path("author");
            String login = text(author.path("user"), "login");
            ranges.add(new Blame.Range(
                    range.path("startingLine").asInt(),
                    range.path("endingLine").asInt(),
                    new Commit(
                            text(node, "oid"),
                            text(node, "messageHeadline"),
                            login.isEmpty() ? text(author, "name") : login,
                            Json.instant(node, "authoredDate"))));
        });
        return new Blame(ranges);
    }

    /** Files a page of the code search: 100 take GitHub several seconds. */
    static final int CODE_PAGE = 50;

    /** GitHub lists no more of what a search finds. */
    private static final int CODE_LIMIT = 1000;

    /** Without it GitHub names the files alone, not the lines that match. */
    private static final Map<String, String> TEXT_MATCHES = Map.of("Accept", "application/vnd.github.text-match+json");

    private static final Pattern COMMIT = Pattern.compile("[?&]ref=([0-9a-fA-F]{40})(?:&|$)");

    /**
     * Blocking. Page {@code page}, from 1, of the files GitHub's code search finds for {@code terms}, sent as they are.
     * One request against the code search rate limit, 10 a minute.
     *
     * @throws SearchLimited when that limit is spent
     */
    public CodeMatches searchCode(String terms, int page) throws IOException {
        String path = "/search/code?q=" + URLEncoder.encode(terms, StandardCharsets.UTF_8) + "&per_page=" + CODE_PAGE
                + "&page=" + page;
        GitHubHttp.Response response =
                http.exchange(http.token(), "GET", path, Optional.empty(), TEXT_MATCHES, GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            String detail = GitHubHttp.validationDetail(response);
            throw response.status() == 422 && !detail.isEmpty()
                    ? new IOException("GitHub cannot search for this: " + detail)
                    : GitHubHttp.searchFailure(response, path);
        }
        JsonNode body = response.json();
        List<CodeMatches.File> files = new ArrayList<>();
        body.path("items").forEach(item -> codeFile(item).ifPresent(files::add));
        int total = body.path("total_count").asInt(0);
        return new CodeMatches(
                files,
                total,
                page * CODE_PAGE < Math.min(total, CODE_LIMIT),
                body.path("incomplete_results").asBoolean(false));
    }

    private static Optional<CodeMatches.File> codeFile(JsonNode item) {
        String path = text(item, "path");
        Matcher commit = COMMIT.matcher(text(item, "url"));
        Optional<RepoRef> repo = RepoRef.parse(text(item.path("repository"), "full_name"));
        if (path.isEmpty() || repo.isEmpty() || !commit.find()) {
            return Optional.empty();
        }
        List<CodeMatches.Hit> hits = new ArrayList<>();
        item.path("text_matches").forEach(match -> {
            if ("content".equals(text(match, "property"))) {
                hits.addAll(hits(text(match, "fragment"), match.path("matches")));
            }
        });
        return Optional.of(new CodeMatches.File(repo.get(), path, commit.group(1), text(item, "html_url"), hits));
    }

    /** The lines of {@code fragment} that hold a match, in order. GitHub counts the indices in bytes of UTF-8. */
    private static List<CodeMatches.Hit> hits(String fragment, JsonNode matches) {
        String excerpt = fragment.replace("\r\n", "\n");
        List<String> lines = List.of(excerpt.split("\n", -1));
        byte[] bytes = fragment.getBytes(StandardCharsets.UTF_8);
        TreeMap<Integer, List<CodeMatches.Range>> ranges = new TreeMap<>();
        for (JsonNode match : matches) {
            int from = match.path("indices").path(0).asInt(-1);
            int to = match.path("indices").path(1).asInt(-1);
            if (from < 0 || from >= to || to > bytes.length) {
                continue;
            }
            String before = new String(bytes, 0, from, StandardCharsets.UTF_8).replace("\r\n", "\n");
            int row = (int) before.chars().filter(c -> c == '\n').count();
            int column = before.length() - before.lastIndexOf('\n') - 1;
            // A match over several lines is marked on its first
            int length = new String(bytes, from, to - from, StandardCharsets.UTF_8).length();
            int end = Math.min(column + length, lines.get(row).length());
            if (end > column) {
                ranges.computeIfAbsent(row, _ -> new ArrayList<>()).add(new CodeMatches.Range(column, end));
            }
        }
        return ranges.entrySet().stream()
                .map(line -> new CodeMatches.Hit(excerpt, line.getKey(), line.getValue()))
                .toList();
    }

    private GitHubHttp.Response get(String path) throws IOException {
        return http.get(path);
    }

    /** GitHub sends a file's content in base64 up to 1 MB, and none past it: the same bound as a clone's file. */
    private static String decoded(JsonNode node) throws IOException {
        long size = node.path("size").asLong(0);
        if (size > CloneFiles.MAX_BYTES || (size > 0 && !"base64".equals(text(node, "encoding")))) {
            throw new IOException(CloneFiles.tooLarge(size));
        }
        try {
            return CloneFiles.text(Base64.getMimeDecoder().decode(text(node, "content")));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("GitHub sent content that is not base64", invalid);
        }
    }
}
