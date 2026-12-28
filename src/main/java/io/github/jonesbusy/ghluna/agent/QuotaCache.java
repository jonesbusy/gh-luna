package io.github.jonesbusy.ghluna.agent;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Reuses an agent's quota for a short time, so opening the list of agents again and again starts no process each time. */
final class QuotaCache {

    static final Duration KEPT = Duration.ofMinutes(1);

    /** One that could not be read is asked again sooner: the user may just have signed in. */
    static final Duration UNREAD_KEPT = Duration.ofSeconds(10);

    private record Entry(CompletableFuture<Quota> quota, long since) {}

    private final Map<AgentKind, Entry> entries = new EnumMap<>(AgentKind.class);
    private final LongSupplier nanos;

    QuotaCache(LongSupplier nanos) {
        this.nanos = nanos;
    }

    /**
     * The quota of {@code kind}, from {@code reader} unless it was read a moment ago or is being read. Blocking.
     *
     * @param fresh whether to read it again whatever its age
     */
    Quota get(AgentKind kind, boolean fresh, Supplier<Quota> reader) {
        CompletableFuture<Quota> mine = new CompletableFuture<>();
        Entry entry;
        synchronized (entries) {
            entry = entries.get(kind);
            if (entry == null || !usable(entry, fresh)) {
                entry = new Entry(mine, nanos.getAsLong());
                entries.put(kind, entry);
            }
        }
        if (entry.quota() == mine) {
            try {
                mine.complete(reader.get());
            } catch (RuntimeException failure) {
                mine.complete(QuotaRequest.REFUSED);
            }
        }
        return entry.quota().join();
    }

    private boolean usable(Entry entry, boolean fresh) {
        if (!entry.quota().isDone()) {
            return true;
        }
        Duration kept = entry.quota().join() instanceof Quota.Unread ? UNREAD_KEPT : KEPT;
        return !fresh && nanos.getAsLong() - entry.since() < kept.toNanos();
    }
}
