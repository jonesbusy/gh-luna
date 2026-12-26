package io.github.jonesbusy.ghluna.tui;

import java.util.Optional;

/**
 * What an issue or a pull request opened from an agent's conversation covers, which Esc brings back: the screen the
 * conversation was over, and the popup as it was, scroll and chosen link included.
 *
 * @param open the repository open then, with what it showed; empty when none was
 * @param list where the agents screen goes back to, which another visit to it meanwhile changes
 */
record ConversationBack(
        AppState.Screen screen,
        AppState.Screen home,
        Optional<AppState.OpenRepo> open,
        AgentList.Back list,
        AgentPopup.Showing showing) {}
