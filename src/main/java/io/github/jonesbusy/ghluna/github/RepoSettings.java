package io.github.jonesbusy.ghluna.github;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The settings of a repository that gh-luna changes: its description, and how its pull requests merge.
 *
 * @param description empty when the repository has none
 * @param merge the merge settings, empty when GitHub kept them to itself: it shows them only to who can push
 * @param editable whether the user's role lets them change the settings
 * @param archived whether the repository is archived, so GitHub refuses any change
 */
public record RepoSettings(String description, Optional<Merge> merge, boolean editable, boolean archived) {

    /** GitHub's limit on a description, in characters. */
    public static final int DESCRIPTION_LIMIT = 350;

    /** A setting that is on or off, in the order the popup lists them. */
    public enum Flag {
        MERGE_COMMITS("allow_merge_commit", "Allow merge commits", MergeMethod.MERGE),
        SQUASH("allow_squash_merge", "Allow squash merging", MergeMethod.SQUASH),
        REBASE("allow_rebase_merge", "Allow rebase merging", MergeMethod.REBASE),
        AUTO_MERGE("allow_auto_merge", "Allow auto-merge", null),
        UPDATE_BRANCH("allow_update_branch", "Always suggest updating branches", null),
        DELETE_BRANCH("delete_branch_on_merge", "Delete head branches after a merge", null);

        private final String api;
        private final String label;
        private final MergeMethod method;

        Flag(String api, String label, MergeMethod method) {
            this.api = api;
            this.label = label;
            this.method = method;
        }

        /** The field of GitHub's REST API. */
        public String api() {
            return api;
        }

        public String label() {
            return label;
        }

        /** The merge method it allows, empty for the settings that are not about one. */
        public Optional<MergeMethod> method() {
            return Optional.ofNullable(method);
        }
    }

    /**
     * @param on the settings that are on
     * @param messages the commit message proposed by each method that writes one, absent when GitHub gave an unknown one
     */
    public record Merge(Set<Flag> on, Map<MergeMethod, CommitText> messages) {

        public Merge {
            on = Set.copyOf(on);
            messages = Map.copyOf(messages);
        }

        public boolean allows(MergeMethod method) {
            return on.stream()
                    .anyMatch(flag -> flag.method().filter(method::equals).isPresent());
        }

        private Merge toggled(Flag flag) {
            Set<Flag> next = EnumSet.noneOf(Flag.class);
            next.addAll(on);
            if (!next.remove(flag)) {
                next.add(flag);
            }
            return new Merge(next, messages);
        }

        private Merge withNextMessage(MergeMethod method) {
            Map<MergeMethod, CommitText> next = new EnumMap<>(MergeMethod.class);
            next.putAll(messages);
            next.merge(method, CommitText.of(method).getFirst(), (current, _) -> current.next());
            return new Merge(on, next);
        }
    }

    public RepoSettings {
        description = description.strip();
    }

    public RepoSettings withDescription(String value) {
        return new RepoSettings(value, merge, editable, archived);
    }

    /** With {@code flag} switched, or unchanged when the merge settings are unknown. */
    public RepoSettings toggled(Flag flag) {
        return new RepoSettings(description, merge.map(known -> known.toggled(flag)), editable, archived);
    }

    /** With the next commit message for {@code method}. */
    public RepoSettings withNextMessage(MergeMethod method) {
        return new RepoSettings(description, merge.map(known -> known.withNextMessage(method)), editable, archived);
    }

    /** What differs from {@code before}: only this is sent, so a setting changed meanwhile by someone else is kept. */
    public Changes since(RepoSettings before) {
        Optional<String> text = description.equals(before.description) ? Optional.empty() : Optional.of(description);
        if (merge.isEmpty() || before.merge.isEmpty()) {
            return new Changes(text, Map.of(), List.of());
        }
        Merge now = merge.get();
        Merge then = before.merge.get();
        Map<Flag, Boolean> flags = new EnumMap<>(Flag.class);
        for (Flag flag : Flag.values()) {
            if (now.on().contains(flag) != then.on().contains(flag)) {
                flags.put(flag, now.on().contains(flag));
            }
        }
        // GitHub refuses the message of a method the repository does not allow
        List<CommitText> messages = now.messages().values().stream()
                .filter(message -> now.allows(message.method()))
                .filter(message -> message != then.messages().get(message.method()))
                .sorted()
                .toList();
        return new Changes(text, flags, messages);
    }

    /**
     * The settings to send to GitHub.
     *
     * @param description the new description, blank to remove it; empty when it does not change
     * @param flags the settings to turn on or off
     * @param messages the commit messages to set
     */
    public record Changes(Optional<String> description, Map<Flag, Boolean> flags, List<CommitText> messages) {

        public Changes {
            flags = Map.copyOf(flags);
            messages = List.copyOf(messages);
        }

        public boolean isEmpty() {
            return description.isEmpty() && flags.isEmpty() && messages.isEmpty();
        }
    }
}
