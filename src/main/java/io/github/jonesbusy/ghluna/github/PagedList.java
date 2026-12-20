package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Reads a REST list GitHub pages by number, the way every long list of gh-luna is read: the first page alone and
 * reported at once, then {@link #PARALLEL} pages side by side, each batch reported as it arrives. Every page is saved by
 * {@link ListCache} and asked again with its ETag, so an unchanged list costs no rate limit. A saved copy is reported
 * first, and the list on screen never shrinks while GitHub's pages replace it. Read-only: GET requests only.
 *
 * <p>The page bodies are reported as GitHub sent them: the caller turns them into its own items.
 */
final class PagedList {

    /** Pages asked side by side: enough to read a large list quickly, few enough to stay clear of abuse limits. */
    static final int PARALLEL = 4;

    /**
     * One report of a list.
     *
     * @param bodies the pages, in order: while {@code reading}, the saved pages after the ones read fill the end
     * @param savedAt set when the pages are a saved copy, as old as its oldest page
     * @param failure set when GitHub could not answer: the pages are then the saved copy, or the pages read before
     * @param more whether GitHub has items after these pages
     * @param pages how many of GitHub's pages the list holds: the next read starts after them
     * @param reading whether more reports of the same read follow
     */
    record Read(
            List<JsonNode> bodies,
            Optional<Instant> savedAt,
            Optional<String> failure,
            boolean more,
            int pages,
            boolean reading) {

        Read {
            bodies = List.copyOf(bodies);
        }
    }

    private final GitHubHttp http;
    private final ListCache cache;
    private final int perPage;
    private final int lastPage;
    private final int parallel;

    /**
     * @param perPage the items a full page holds: a shorter page is the last one
     * @param lastPage the last page GitHub lists by number: past it, it answers 422
     */
    PagedList(GitHubHttp http, ListCache cache, int perPage, int lastPage) {
        this(http, cache, perPage, lastPage, PARALLEL);
    }

    /** {@code parallel} pages are asked side by side: more for a list read whole, such as the repositories. */
    PagedList(GitHubHttp http, ListCache cache, int perPage, int lastPage, int parallel) {
        this.http = http;
        this.cache = cache;
        this.perPage = perPage;
        this.lastPage = lastPage;
        this.parallel = parallel;
    }

    int perPage() {
        return perPage;
    }

    int lastPage() {
        return lastPage;
    }

    /**
     * Blocking. The first {@code pages} pages of the list at {@code path}, until a page is not full. With {@code
     * showSaved}, the saved copy is reported first, and each batch is reported with the saved pages after it. Without
     * it, after a change the saved copy may predate, only the final list is reported. When a page fails, the saved copy
     * is reported with the reason; with no saved copy, the pages already read are, or the failure is thrown when there
     * are none.
     */
    void read(Token token, String path, int pages, boolean showSaved, Consumer<Read> reporter) throws IOException {
        int wanted = Math.max(1, Math.min(pages, lastPage));
        List<ListCache.Entry> saved = new ArrayList<>();
        for (int page = 1; page <= wanted; page++) {
            Optional<ListCache.Entry> entry = cache.read(token, pagePath(path, page));
            if (entry.isEmpty()) {
                break;
            }
            saved.add(entry.get());
            if (entry.get().body().size() < perPage) {
                break;
            }
        }
        if (showSaved && !saved.isEmpty()) {
            reporter.accept(savedRead(saved, Optional.empty(), true));
        }
        List<JsonNode> bodies = new ArrayList<>();
        try {
            AtomicReference<String> link = new AtomicReference<>();
            bodies.add(fetch(token, pagePath(path, 1), savedPage(saved, 1), link));
            int last = Math.min(wanted, lastOf(link.get()));
            while (bodies.size() < last && bodies.getLast().size() >= perPage) {
                if (showSaved) {
                    reporter.accept(growing(bodies, saved));
                }
                int from = bodies.size() + 1;
                for (JsonNode body : batch(token, path, from, Math.min(last, from + parallel - 1), saved)) {
                    bodies.add(body);
                    if (body.size() < perPage) {
                        break;
                    }
                }
            }
        } catch (IOException failure) {
            if (!saved.isEmpty()) {
                reporter.accept(savedRead(saved, Optional.of(messageOf(failure)), false));
            } else if (!bodies.isEmpty()) {
                // What was read stays; the end of the list reads the rest again
                reporter.accept(new Read(
                        bodies, Optional.empty(), Optional.of(messageOf(failure)), true, bodies.size(), false));
            } else {
                throw failure;
            }
            return;
        }
        reporter.accept(new Read(bodies, Optional.empty(), Optional.empty(), full(bodies), bodies.size(), false));
    }

    /**
     * Blocking. The {@code count} pages after the {@code after} first, read side by side, for a list scrolled near its
     * end. Each is asked with the ETag of its saved copy, and saved. The list goes no further than its last page.
     */
    Read more(Token token, String path, int after, int count) throws IOException {
        int from = after + 1;
        int to = Math.min(lastPage, after + count);
        if (from > to) {
            return new Read(List.of(), Optional.empty(), Optional.empty(), true, after, false);
        }
        List<ListCache.Entry> saved = new ArrayList<>();
        for (int page = 1; page <= to; page++) {
            // Only the pages asked need their copy: the ones before stay empty and are never read
            saved.add(
                    page < from ? null : cache.read(token, pagePath(path, page)).orElse(null));
        }
        List<JsonNode> bodies = new ArrayList<>();
        for (JsonNode body : batch(token, path, from, to, saved)) {
            bodies.add(body);
            if (body.size() < perPage) {
                break;
            }
        }
        return new Read(bodies, Optional.empty(), Optional.empty(), full(bodies), after + bodies.size(), false);
    }

    /**
     * The pages read so far, then the saved pages after them: the list as it will be once read, so it does not shrink to
     * the first page and grow back.
     */
    private Read growing(List<JsonNode> bodies, List<ListCache.Entry> saved) {
        List<JsonNode> shown = new ArrayList<>(bodies);
        saved.stream().skip(bodies.size()).map(ListCache.Entry::body).forEach(shown::add);
        return new Read(shown, Optional.empty(), Optional.empty(), true, bodies.size(), true);
    }

    /**
     * Pages {@code from} to {@code to}, asked side by side, in their order, up to the first that is not full. When one
     * fails, the pages before it are returned; when the first fails, the failure is thrown.
     */
    private List<JsonNode> batch(Token token, String path, int from, int to, List<ListCache.Entry> saved)
            throws IOException {
        if (from == to) {
            return List.of(fetch(token, pagePath(path, from), savedPage(saved, from)));
        }
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<JsonNode>> asked = new ArrayList<>();
            for (int page = from; page <= to; page++) {
                String next = pagePath(path, page);
                Optional<ListCache.Entry> entry = savedPage(saved, page);
                asked.add(pool.submit(() -> fetch(token, next, entry)));
            }
            List<JsonNode> bodies = new ArrayList<>();
            for (Future<JsonNode> page : asked) {
                JsonNode body;
                try {
                    body = answer(page);
                } catch (IOException | RuntimeException failure) {
                    if (bodies.isEmpty()) {
                        throw failure;
                    }
                    // The pages before it are kept; the next batch starts with the one that failed
                    asked.forEach(later -> later.cancel(true));
                    break;
                }
                bodies.add(body);
                if (body.size() < perPage) {
                    // The end of the list: the pages asked after it hold nothing, and a failure of one does not count
                    asked.forEach(later -> later.cancel(true));
                    break;
                }
            }
            return bodies;
        }
    }

    /** The saved copy of a page, when there is one. */
    private static Optional<ListCache.Entry> savedPage(List<ListCache.Entry> saved, int page) {
        return page <= saved.size() ? Optional.ofNullable(saved.get(page - 1)) : Optional.empty();
    }

    /** A page read on another thread, with the exception a direct read throws. */
    private static JsonNode answer(Future<JsonNode> page) throws IOException {
        try {
            return page.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", interrupted);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof IOException io) {
                throw io;
            }
            if (failure.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IOException(failure.getCause());
        }
    }

    /**
     * The last page of a list, as the {@code Link} header of its first page names it, so no page past the end is asked.
     * An unchanged first page (304, {@code null} here) has no header, and a large list names only its next page: both
     * are read until a page is not full. A first page with no link is the only one.
     */
    private int lastOf(String link) {
        if (link == null || (!link.contains("rel=\"last\"") && GitHubHttp.hasNext(link))) {
            return lastPage;
        }
        return link.contains("rel=\"last\"") ? GitHubHttp.lastPage(link) : 1;
    }

    /** The address of one page: the first is {@code path} itself, so its saved copy keeps its name. */
    static String pagePath(String path, int page) {
        return page == 1 ? path : path + "&page=" + page;
    }

    /** A saved list, as old as its oldest page. {@code reading} says GitHub is being asked for it again. */
    private Read savedRead(List<ListCache.Entry> saved, Optional<String> failure, boolean reading) {
        List<JsonNode> bodies = saved.stream().map(ListCache.Entry::body).toList();
        Instant oldest = saved.stream()
                .map(ListCache.Entry::confirmedAt)
                .min(Instant::compareTo)
                .orElseThrow();
        return new Read(bodies, Optional.of(oldest), failure, full(bodies), bodies.size(), reading);
    }

    /** True when the last page read was full: GitHub has more after it. */
    private boolean full(List<JsonNode> bodies) {
        return !bodies.isEmpty() && bodies.getLast().size() >= perPage;
    }

    /**
     * Asks GitHub, sending the saved ETag. A 304 answer reuses the saved body and records the confirmation. Every 200
     * answer replaces the saved copy, unless a read started later saved its answer first.
     */
    JsonNode fetch(Token token, String path, Optional<ListCache.Entry> saved) throws IOException {
        return fetch(token, path, saved, new AtomicReference<>());
    }

    /** As {@link #fetch(Token, String, Optional)}, and sets {@code link} to the {@code Link} header of a 200 answer. */
    JsonNode fetch(Token token, String path, Optional<ListCache.Entry> saved, AtomicReference<String> link)
            throws IOException {
        Map<String, String> headers = saved.flatMap(ListCache.Entry::etag)
                .map(etag -> Map.of("If-None-Match", etag))
                .orElse(Map.of());
        // Stamped before asking, so the cache can tell which of two overlapping reads is the newer
        Instant now = Instant.now();
        GitHubHttp.Response response = http.exchange(token, "GET", path, Optional.empty(), headers, GitHubHttp.TIMEOUT);
        if (response.status() == 304 && saved.isPresent()) {
            ListCache.Entry entry = saved.get();
            cache.write(token, path, new ListCache.Entry(entry.etag(), now, entry.body()));
            return entry.body();
        }
        if (response.status() != 200) {
            // GitHub's message says why, such as a search rate limit
            throw GitHubHttp.listFailure(response, path);
        }
        JsonNode body = response.json();
        cache.write(token, path, new ListCache.Entry(response.etag(), now, body));
        link.set(response.link().orElse(""));
        return body;
    }

    static String messageOf(IOException failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }
}
