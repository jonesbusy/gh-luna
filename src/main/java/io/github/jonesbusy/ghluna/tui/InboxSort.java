package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Notification;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The orders {@code S} offers on the inbox, the default first. Ties keep the newest thread first. */
public enum InboxSort {
    NEWEST("Newest first", Comparator.comparing(Notification::updatedAt).reversed()),
    OLDEST("Oldest first", Comparator.comparing(Notification::updatedAt)),
    UNREAD("Unread first", Comparator.comparing(Notification::unread).reversed()),
    REPOSITORY("Repository", Comparator.comparing(Notification::repo)),
    REASON("Reason", Comparator.comparing(thread -> thread.reasonWord().toLowerCase(Locale.ROOT)));

    private final String label;
    private final Comparator<Notification> order;

    InboxSort(String label, Comparator<Notification> order) {
        this.label = label;
        this.order = order;
    }

    public String label() {
        return label;
    }

    List<Notification> sorted(List<Notification> threads) {
        Comparator<Notification> newest =
                Comparator.comparing(Notification::updatedAt).reversed();
        return threads.stream().sorted(order.thenComparing(newest)).toList();
    }
}
