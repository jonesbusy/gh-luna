package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * One release of a repository, as the releases tab lists it.
 *
 * @param tag the tag it points at, such as {@code v1.2.0}
 * @param name its title on GitHub; blank when it has none, and the tag stands for it
 * @param notes its release notes, in Markdown
 * @param latest whether GitHub marks it as the repository's latest release
 * @param publishedAt when it was published; for a draft, when it was created
 * @param target the branch or commit the tag was made from
 * @param assets the files uploaded to it
 * @param sources the archives of the source code GitHub makes from the tag; none for a draft, whose tag may not exist
 */
public record Release(
        long id,
        String tag,
        String name,
        String notes,
        boolean draft,
        boolean prerelease,
        boolean latest,
        String author,
        Instant publishedAt,
        String target,
        String url,
        List<Asset> assets,
        List<Asset> sources) {

    public Release {
        assets = List.copyOf(assets);
        sources = List.copyOf(sources);
    }

    /**
     * A file to download.
     *
     * @param size in bytes; 0 for a source archive, whose size GitHub does not tell
     * @param downloads how many times it was downloaded; 0 for a source archive
     * @param url the link that downloads it
     * @param source whether it is an archive of the source code rather than an uploaded file
     */
    public record Asset(String name, long size, int downloads, String url, boolean source) {}

    /** What the list shows as its title: its name, or the tag when it has none. */
    public String title() {
        return name.isBlank() ? tag : name;
    }

    /** The uploaded files, then the source archives: every link the release offers. */
    public List<Asset> downloads() {
        List<Asset> all = new ArrayList<>(assets);
        all.addAll(sources);
        return List.copyOf(all);
    }

    /** How many times its uploaded files were downloaded, together. */
    public long downloadCount() {
        return assets.stream().mapToLong(Asset::downloads).sum();
    }

    /** What kind of release it is, in one word: a draft, a pre-release, the latest one, or none of these. */
    public String kind() {
        if (draft) {
            return "Draft";
        }
        if (prerelease) {
            return "Pre-release";
        }
        return latest ? "Latest" : "";
    }
}
