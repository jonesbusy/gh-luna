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
            Action action = KeyMap.actionFor(key, model.state().picker().filtering());
            if (action != Action.Command.NONE) {
                run(model.update(action));
                return EventResult.HANDLED;
            }
        }
        return EventResult.UNHANDLED;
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

        RepoListing listing;
        try {
            listing =
                    lister.list(partial -> runner().runOnRenderThread(() -> model.onRemote(load.requestId(), partial)));
        } catch (Throwable failure) {
            // Anything that escapes would leave the picker on "loading" forever, so it becomes a visible state
            String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            listing = new RepoListing.Failed(message);
        }
        RepoListing last = listing;
        runner().runOnRenderThread(() -> model.onRemote(load.requestId(), last));
    }
}
