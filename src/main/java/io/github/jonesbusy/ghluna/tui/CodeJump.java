package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.repo.Readmes;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Pattern;

/** A read-only viewer above the source, independent of the checkout and its file tree. */
sealed interface CodeJump {
    String url();

    record Loading(String url, long id, TextLinks.Destination target) implements CodeJump {}

    record Failed(String url, String message) implements CodeJump {}

    record Diff(String url, String repo, PullPopup.Diff diff) implements CodeJump {}

    record File(String url, RepoPopup.File file, CommentText.Links links, int end, String notice) implements CodeJump {
        private static final Pattern LINES = Pattern.compile("L([1-9][0-9]{0,8})(?:-L?([1-9][0-9]{0,8}))?");

        File moved(RepoPopup.File value) {
            return new File(url, value, links, end, notice);
        }

        static File open(Loading read, ContentClient.Blob blob, int width, int height) {
            var target = read.target();
            var links = CommentText.Links.of(target.repo().fullName(), blob.commit(), blob.path());
            var file = RepoPopup.File.onGitHub(read.id(), blob.path(), blob.commit(), Readmes.markdown(blob.path()))
                    .withText(blob.text());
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
    }
}
