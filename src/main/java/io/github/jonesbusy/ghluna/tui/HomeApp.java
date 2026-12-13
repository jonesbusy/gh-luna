package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.layout.Size;
import dev.tamboui.toolkit.app.ToolkitApp;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.event.EventResult;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.event.Event;
import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.github.AccountLookup;
import io.github.jonesbusy.ghluna.github.LookupResult;
import java.time.Duration;

/**
 * Glue between TamboUI and the screen: keys go through {@link KeyMap} to the {@link HomeModel}, effects run here, and
 * {@link HomeView} draws the state. TamboUI restores the terminal when {@link #run()} returns or throws, and its
 * shutdown hook does the same on Ctrl+C or SIGTERM.
 */
public final class HomeApp extends ToolkitApp {

    private final HomeModel model = new HomeModel();
    private final AccountLookup lookup;
    private final HomeView view;

    public HomeApp(AccountLookup lookup, HomeView view) {
        this.lookup = lookup;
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
            Action action = KeyMap.actionFor(key);
            if (action != Action.NONE) {
                run(model.update(action));
                return EventResult.HANDLED;
            }
        }
        return EventResult.UNHANDLED;
    }

    private void run(HomeModel.Effect effect) {
        switch (effect) {
            case HomeModel.Effect.Quit ignored -> quit();
            case HomeModel.Effect.Load load ->
                Thread.ofVirtual().name("gh-luna-lookup").start(() -> {
                    LookupResult result = lookup.lookup();
                    runner().runOnRenderThread(() -> model.onLoaded(load.requestId(), result));
                });
            case HomeModel.Effect.Nothing ignored -> {}
        }
    }
}
