package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.ArrayList;
import java.util.List;

/** Reads the effects a model returns, batches opened. */
final class Effects {

    private Effects() {}

    static List<Effect> flatten(Effect effect) {
        List<Effect> all = new ArrayList<>();
        if (effect instanceof Effect.Batch batch) {
            batch.effects().forEach(each -> all.addAll(flatten(each)));
        } else {
            all.add(effect);
        }
        return all;
    }

    /** The one effect of {@code kind} in {@code effect}: fails when there is none. */
    static <T extends Effect> T find(Effect effect, Class<T> kind) {
        return flatten(effect).stream()
                .filter(kind::isInstance)
                .map(kind::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + kind.getSimpleName() + " in " + effect));
    }
}
