package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.List;
import java.util.Optional;

/** Who owns a fork, as the fork popup sorts and labels it: the user, one of their organisations, or someone else. */
enum ForkOwner {
    YOURS,
    ORGANISATION,
    OTHER;

    static ForkOwner of(RepoRef fork, Optional<String> login, List<String> organisations) {
        if (login.map(fork.owner()::equalsIgnoreCase).orElse(false)) {
            return YOURS;
        }
        return organisations.stream().anyMatch(fork.owner()::equalsIgnoreCase) ? ORGANISATION : OTHER;
    }
}
