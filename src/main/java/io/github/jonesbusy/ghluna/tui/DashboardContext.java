package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Whose repositories the dashboard lists: every owner GitHub lets the user search, or one organisation or user. GitHub
 * applies it to the searches, before their limit; the filter of each tile then narrows the rows on its own. It lasts as
 * long as gh-luna runs and is never saved.
 *
 * @param owner the login whose repositories are listed, or empty for everything
 * @param chooser the popup {@code c} opens, while it is open
 * @param edited whether an item changed here since the start: a search saved before may still hold its old state, so the
 *     next context is asked of GitHub again
 */
public record DashboardContext(Optional<String> owner, Optional<Chooser> chooser, boolean edited) {

    /**
     * The popup's choice so far. It is kept by login rather than by row, so it stays on its option when the
     * organisations arrive.
     *
     * @param at the option under the cursor, empty for everything
     * @param login a login typed by the user, which Enter takes instead of the option; empty when none
     * @param error why the typed login was refused, or empty
     */
    public record Chooser(Optional<String> at, String login, String error) {

        Chooser typed(String value) {
            return new Chooser(at, value, "");
        }

        Chooser refused(String reason) {
            return new Chooser(at, login, reason);
        }

        /** The arrows go back to the options: what was typed goes. */
        Chooser moved(List<Optional<String>> options, int delta) {
            int next = Clamp.to(index(options) + delta, options.size() - 1);
            return new Chooser(options.get(next), "", "");
        }

        int index(List<Optional<String>> options) {
            return Math.max(0, options.indexOf(at));
        }
    }

    static DashboardContext everything() {
        return new DashboardContext(Optional.empty(), Optional.empty(), false);
    }

    /**
     * What the popup lists: everything, the user's own account, their organisations, then the owner shown when it is
     * none of these.
     */
    List<Optional<String>> options(Optional<String> login, List<String> organisations) {
        List<Optional<String>> options = new ArrayList<>();
        options.add(Optional.empty());
        login.ifPresent(own -> options.add(Optional.of(own)));
        organisations.forEach(organisation -> options.add(Optional.of(organisation)));
        if (options.stream().noneMatch(this::shows)) {
            options.add(owner);
        }
        return options;
    }

    /** Whether {@code option} is the context shown. GitHub ignores the case of a login. */
    boolean shows(Optional<String> option) {
        return option.map(login -> owner.filter(login::equalsIgnoreCase).isPresent())
                .orElse(owner.isEmpty());
    }

    boolean holds(RepoRef repo) {
        return owner.isEmpty() || owner.get().equalsIgnoreCase(repo.owner());
    }

    DashboardContext withOwner(Optional<String> value) {
        return new DashboardContext(value, Optional.empty(), edited);
    }

    DashboardContext withChooser(Optional<Chooser> value) {
        return new DashboardContext(owner, value, edited);
    }

    DashboardContext withEdited() {
        return edited ? this : new DashboardContext(owner, chooser, true);
    }
}
