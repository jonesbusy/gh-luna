package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.LookupResult;

/**
 * State transitions of the home screen. Pure: no I/O, no threads. Side effects are returned as {@link Effect}s for
 * the app loop to run.
 */
public final class HomeModel {

    /** What the app loop must do after a transition. */
    public sealed interface Effect {
        Effect NONE = new Nothing();
        Effect QUIT = new Quit();

        record Nothing() implements Effect {}

        record Quit() implements Effect {}

        /** Start an account lookup and report it back with {@link #onLoaded(long, LookupResult)}. */
        record Load(long requestId) implements Effect {}
    }

    private HomeState state = HomeState.initial();

    public HomeState state() {
        return state;
    }

    /** First lookup when the screen opens. */
    public Effect start() {
        return update(Action.REFRESH);
    }

    public Effect update(Action action) {
        return switch (action) {
            case QUIT -> Effect.QUIT;
            case REFRESH -> {
                if (state.loading()) {
                    yield Effect.NONE;
                }
                state = state.startLoading();
                yield new Effect.Load(state.requestId());
            }
            case TOGGLE_HELP -> {
                state = state.withHelp(!state.helpVisible());
                yield Effect.NONE;
            }
            case CLOSE_OVERLAY -> {
                state = state.withHelp(false);
                yield Effect.NONE;
            }
            case NONE -> Effect.NONE;
        };
    }

    /** Applies a lookup result, unless a newer lookup replaced it. */
    public void onLoaded(long requestId, LookupResult result) {
        if (requestId == state.requestId()) {
            state = state.withAccount(result);
        }
    }
}
