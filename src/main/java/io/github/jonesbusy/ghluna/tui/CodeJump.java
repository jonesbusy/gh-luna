package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.CodeMatches;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.repo.Readmes;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** A read-only viewer above the source, independent of the checkout and its file tree. */
sealed interface CodeJump {
    String url();

    /** What {@code /} finds in the file or the commit: it goes when the viewer closes. */
    default TextSearch search() {
        return TextSearch.NONE;
    }

    default CodeJump withSearch(TextSearch value) {
        return this;
    }

    /** @param hit the line of a code search to open the file at: its number is known once the file is read */
    record Loading(String url, long id, TextLinks.Destination target, Optional<CodeMatches.Hit> hit)
            implements CodeJump {
        Loading(String url, long id, TextLinks.Destination target) {
            this(url, id, target, Optional.empty());
        }
    }

    record Failed(String url, String message) implements CodeJump {}

    record Diff(String url, String repo, PullPopup.Diff diff, TextSearch search) implements CodeJump {
        Diff(String url, String repo, PullPopup.Diff diff) {
            this(url, repo, diff, TextSearch.NONE);
        }

        Diff moved(PullPopup.Diff value) {
            return new Diff(url, repo, value, search);
        }

        @Override
        public Diff withSearch(TextSearch value) {
            return new Diff(url, repo, diff, value);
        }
    }

    record File(String url, RepoPopup.File file, CommentText.Links links, int end, String notice, TextSearch search)
            implements CodeJump {
        private static final Pattern LINES = Pattern.compile("L([1-9][0-9]{0,8})(?:-L?([1-9][0-9]{0,8}))?");

        File(String url, RepoPopup.File file, CommentText.Links links, int end, String notice) {
            this(url, file, links, end, notice, TextSearch.NONE);
        }

        File moved(RepoPopup.File value) {
            return new File(url, value, links, end, notice, search);
        }

        @Override
        public File withSearch(TextSearch value) {
            return new File(url, file, links, end, notice, value);
        }

        static File open(Loading read, ContentClient.Blob blob, int width, int height) {
            var target = read.target();
            var links = CommentText.Links.of(target.repo().fullName(), blob.commit(), blob.path());
            var file = RepoPopup.File.onGitHub(read.id(), blob.path(), blob.commit(), Readmes.markdown(blob.path()))
                    .withText(blob.text());
            if (read.hit().isPresent()) return atHit(read, read.hit().get(), file, links, width, height);
            String anchor = target.focus().orElse("");
            if (anchor.isEmpty()) return new File(read.url(), file, links, -1, "");
            int visible = AppView.readerRows(height);
            var lines = LINES.matcher(anchor);
            if (lines.matches()) {
                int start = Integer.parseInt(lines.group(1));
                int end = lines.group(2) == null ? start : Integer.parseInt(lines.group(2));
                if (start <= end && end <= file.lineCount())
                    return new File(read.url(), file.at(start - 1, visible), links, end - 1, "");
            } else if (file.laidOut()) {
                var rows = CommentText.layout(blob.text(), AppView.readerTextWidth(width), links);
                var used = new HashSet<String>();
                for (int i = 0; i < rows.size(); i++) {
                    var row = rows.get(i);
                    if (row.kind() != CommentText.Kind.HEADING) continue;
                    String base = row.text()
                            .strip()
                            .toLowerCase(Locale.ROOT)
                            .replaceAll("[^\\p{L}\\p{N} _-]", "")
                            .replace(' ', '-');
                    String slug = base;
                    for (int suffix = 1; !used.add(slug); suffix++) slug = base + "-" + suffix;
                    if (slug.equalsIgnoreCase(anchor))
                        return new File(read.url(), file.scrolledTo(i, rows.size() - visible), links, -1, "");
                }
            }
            return new File(read.url(), file, links, -1, "Anchor not found: #" + anchor);
        }

        /** At the line of the match, shifted sideways when the match is past the right edge. */
        private static File atHit(
                Loading read,
                CodeMatches.Hit hit,
                RepoPopup.File file,
                CommentText.Links links,
                int width,
                int height) {
            var found = hit.lineIn(file.text().orElseThrow());
            if (found.isEmpty()) return new File(read.url(), file, links, -1, "The match is not in this file");
            int line = found.getAsInt();
            var at = file.at(line, AppView.readerRows(height));
            var range = hit.ranges().getFirst();
            int from = shownLength(hit.line().substring(0, range.from()));
            int to = from + shownLength(hit.line().substring(range.from(), range.to()));
            int room = AppView.codeRoom(width, file.lineCount(), false);
            if (to > room) at = at.shifted(Math.max(0, from - room / 3));
            // GitHub numbers the lines of a Markdown file in its source only
            String url = read.url() + (file.markdown() ? "?plain=1" : "") + "#L" + (line + 1);
            return new File(url, at, links, line, "");
        }

        private static int shownLength(String text) {
            return text.replace("\t", "    ").length();
        }
    }
}
