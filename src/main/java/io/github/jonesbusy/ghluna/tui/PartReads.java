package io.github.jonesbusy.ghluna.tui;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The parts of an item GitHub is asked for, each on its own.
 *
 * @param failures why a part could not be read, by part
 * @param loading the request each part waits for: an answer to an older one is dropped
 */
record PartReads<P>(Map<P, String> failures, Map<P, Long> loading) {

    PartReads {
        failures = Map.copyOf(failures);
        loading = Map.copyOf(loading);
    }

    static <P> PartReads<P> none() {
        return new PartReads<>(Map.of(), Map.of());
    }

    Optional<String> failure(P part) {
        return Optional.ofNullable(failures.get(part));
    }

    boolean busy() {
        return !loading.isEmpty();
    }

    boolean loading(P part) {
        return loading.containsKey(part);
    }

    boolean awaits(P part, long requestId) {
        Long awaited = loading.get(part);
        return awaited != null && awaited == requestId;
    }

    PartReads<P> requesting(Set<P> parts, long requestId) {
        Map<P, Long> next = new HashMap<>(loading);
        parts.forEach(part -> next.put(part, requestId));
        return new PartReads<>(failures, next);
    }

    PartReads<P> answered(P part) {
        return new PartReads<>(without(failures, part), without(loading, part));
    }

    PartReads<P> failed(P part, String message) {
        Map<P, String> next = new HashMap<>(failures);
        next.put(part, message);
        return new PartReads<>(next, without(loading, part));
    }

    private static <P, V> Map<P, V> without(Map<P, V> from, P part) {
        Map<P, V> next = new HashMap<>(from);
        next.remove(part);
        return next;
    }
}
