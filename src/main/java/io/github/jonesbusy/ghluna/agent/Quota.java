package io.github.jonesbusy.ghluna.agent;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** What is left of an agent's plan, as the agent itself says it. Never holds an account, an email or an organization. */
public sealed interface Quota {

    /** What is left in each window of the plan, the shortest first; at least one. */
    record Left(List<Window> windows) implements Quota {

        public Left {
            windows = List.copyOf(windows);
            if (windows.isEmpty()) {
                throw new IllegalArgumentException("No window");
            }
        }

        /** When the agent works again: once the last of its exhausted windows is reset. Empty when none is exhausted. */
        public Optional<Instant> back() {
            return windows.stream()
                    .filter(Window::exhausted)
                    .flatMap(window -> window.resets().stream())
                    .max(Comparator.naturalOrder());
        }
    }

    /** The plan has no limit. */
    record Unlimited() implements Quota {}

    /** It could not be read, which says nothing of what is left. {@code why} is gh-luna's own words. */
    record Unread(String why) implements Quota {}

    /** The agent has none of its own: it depends on the provider behind it. */
    record ByProvider() implements Quota {}

    /**
     * One limit of the plan.
     *
     * @param label its short name: {@code 5h}, {@code week}, {@code credits}
     * @param percent what is left, from 0 to 100; 0 only when nothing is
     * @param amount what is left in numbers, when the agent gives them
     * @param resets when it is full again, when the agent says so
     */
    record Window(String label, int percent, Optional<Amount> amount, Optional<Instant> resets) {

        /** Under this share left, a window is low. */
        static final int LOW = 20;

        public Window {
            if (percent < 0 || percent > 100) {
                throw new IllegalArgumentException("Not a share: " + percent);
            }
        }

        /** The window with the share {@code left}, rounded down but never to 0 while some is left. */
        static Window of(String label, double left, Optional<Amount> amount, Optional<Instant> resets) {
            double share = Math.min(100, Math.max(0, left));
            return new Window(label, share > 0 ? Math.max(1, (int) share) : 0, amount, resets);
        }

        public boolean exhausted() {
            return percent == 0;
        }

        public boolean low() {
            return percent > 0 && percent < LOW;
        }
    }

    record Amount(long left, long total) {}

    /** The name of a window that lasts {@code minutes}: {@code 5h}, {@code week}, {@code 3d}. */
    static String label(long minutes) {
        Duration length = Duration.ofMinutes(minutes);
        if (length.equals(Duration.ofDays(7))) {
            return "week";
        }
        if (minutes % (24 * 60) == 0) {
            return length.toDays() + "d";
        }
        return minutes % 60 == 0 ? length.toHours() + "h" : minutes + "m";
    }
}
