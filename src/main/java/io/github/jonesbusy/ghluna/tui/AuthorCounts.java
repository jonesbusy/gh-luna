package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.AuthorCount;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * What the author of the item on screen has open in its repository. GitHub is asked once the cursor rests on an item,
 * and its answer is kept for the other items of the same author. A count that went out of date shows until the next one
 * replaces it.
 */
final class AuthorCounts {

    /** How long the cursor rests on an item before GitHub is asked: moving through a list asks nothing. */
    static final Duration REST = Duration.ofMillis(400);

    /** How long an answer, or a failure, stands before GitHub is asked again. */
    static final Duration KEPT = Duration.ofMinutes(10);

    record Author(RepoRef repo, String login) {}

    private record Answer(Optional<AuthorCount> count, Instant at) {}

    private final Map<Author, Answer> answers = new HashMap<>();
    private Optional<Author> asking = Optional.empty();
    private long requestId;
    private Instant notBefore = Instant.MIN;

    /** The read {@code current} needs, if any. A read for another author is given up. */
    AppModel.Effect follow(Optional<Author> current, LongSupplier ids, Instant now) {
        if (current.equals(asking)) {
            return AppModel.Effect.NONE;
        }
        asking = Optional.empty();
        if (current.isEmpty() || isFresh(current.get(), now)) {
            return AppModel.Effect.NONE;
        }
        asking = current;
        requestId = ids.getAsLong();
        Duration delay = now.plus(REST).isBefore(notBefore) ? Duration.between(now, notBefore) : REST;
        return new AppModel.Effect.LoadAuthorCount(
                requestId, current.get().repo(), current.get().login(), delay);
    }

    private boolean isFresh(Author author, Instant now) {
        Answer answer = answers.get(author);
        return answer != null && now.isBefore(answer.at().plus(KEPT));
    }

    boolean wants(long id) {
        return asking.isPresent() && requestId == id;
    }

    /** GitHub's answer, or empty when it could not give one: the count known before then stays. */
    void answered(long id, Optional<AuthorCount> count, Instant now) {
        if (wants(id)) {
            Author author = asking.get();
            answers.put(author, new Answer(count.or(() -> known(author)), now));
            asking = Optional.empty();
        }
    }

    Optional<AuthorCount> known(Author author) {
        return Optional.ofNullable(answers.get(author)).flatMap(Answer::count);
    }

    /** Asks again for every author met from now on, not before {@code from}. */
    void expire(Instant from) {
        answers.replaceAll((_, answer) -> new Answer(answer.count(), Instant.EPOCH));
        asking = Optional.empty();
        notBefore = from;
    }
}
