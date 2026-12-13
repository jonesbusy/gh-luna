package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.LookupResult;

/**
 * Immutable state of the home screen.
 *
 * @param account last lookup result, {@code null} until the first lookup finishes
 * @param loading a lookup is running
 * @param helpVisible the help overlay is open
 * @param requestId id of the latest lookup; older results are dropped
 */
public record HomeState(LookupResult account, boolean loading, boolean helpVisible, long requestId) {

    public static HomeState initial() {
        return new HomeState(null, false, false, 0);
    }

    HomeState withAccount(LookupResult value) {
        return new HomeState(value, false, helpVisible, requestId);
    }

    HomeState startLoading() {
        return new HomeState(account, true, helpVisible, requestId + 1);
    }

    HomeState withHelp(boolean visible) {
        return new HomeState(account, loading, visible, requestId);
    }
}
