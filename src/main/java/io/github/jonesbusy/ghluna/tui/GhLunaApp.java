package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.layout.Size;
import dev.tamboui.toolkit.app.ToolkitApp;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.event.EventResult;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.event.Event;
import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.github.RepoLister;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder;
import java.time.Duration;

/**
 * Glue between TamboUI and the screen: keys go through {@link KeyMap} to the {@link AppModel}, effects run here, and
 * {@link AppView} draws the state. TamboUI restores the terminal when {@link #run()} returns or throws, and its
 * shutdown hook does the same on Ctrl+C or SIGTERM.
 */
public final class GhLunaApp extends ToolkitApp {

    private final AppModel model;
    private final CloneFinder finder;
    private final RepoLister lister;
    private final AppView view;

    public GhLunaApp(AppModel model, CloneFinder finder, RepoLister lister, AppView view) {
        this.model = model;
        this.finder = finder;
        this.lister = lister;
        this.view = view;
    }

    @Override
    protected TuiConfig configure() {
        return TuiConfig.builder()
                .shutdownHook(true)
                .resizeGracePeriod(Duration.ofMillis(50))
                .build();
    }

    @Override
    protected void onStart() {
        setWindowTitle("gh-luna");
        runner().eventRouter().addGlobalHandler(this::onEvent);
        run(model.start());
    }

    @Override
    protected Element render() {
        Size size = runner().tuiRunner().terminal().size();
        return view.render(model.state(), size.width(), size.height());
    }

    private EventResult onEvent(Event event) {
        if (event instanceof KeyEvent key) {
            Action action = KeyMap.actionFor(key, modeOf(model.state()));
            if (action != Action.Command.NONE) {
                Size size = runner().tuiRunner().terminal().size();
                run(model.update(action, AppView.pageRows(size.height())));
                return EventResult.HANDLED;
            }
        }
        return EventResult.UNHANDLED;
    }

    private static KeyMap.Mode modeOf(AppState state) {
        if (state.screen() == AppState.Screen.PICKER && state.picker().context().open()) {
            return KeyMap.Mode.CONTEXT;
        }
        return state.picker().filtering() ? KeyMap.Mode.FILTER : KeyMap.Mode.BROWSE;
    }

    private void run(AppModel.Effect effect) {
        switch (effect) {
            case AppModel.Effect.Quit ignored -> quit();
            case AppModel.Effect.Load load ->
                Thread.ofVirtual().name("gh-luna-load").start(() -> load(load));
            case AppModel.Effect.Nothing ignored -> {}
        }
    }

    /** Runs off the render thread. Results are handed back to the render thread, one call per step. */
    private void load(AppModel.Effect.Load load) {
        // Local scan first: it is fast and shows something while GitHub answers
        var locals = finder.scan(load.root(), CloneFinder.DEFAULT_DEPTH);
        runner().runOnRenderThread(() -> model.onLocals(load.requestId(), locals));

        // The organisation list is small, so it comes before the scope's repositories
        RepoListing owners = safely(lister::owners);
        runner().runOnRenderThread(() -> model.onOwners(load.requestId(), owners));

        RepoListing listing = safely(() -> lister.list(
                load.scope(), partial -> runner().runOnRenderThread(() -> model.onRemote(load.requestId(), partial))));
        runner().runOnRenderThread(() -> model.onRemote(load.requestId(), listing));
    }

    /** Anything that escapes would leave the picker on "loading" forever, so it becomes a visible state. */
    private static RepoListing safely(java.util.function.Supplier<RepoListing> call) {
        try {
            return call.get();
        } catch (Throwable failure) {
            String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            return new RepoListing.Failed(message);
        }
    }
}
