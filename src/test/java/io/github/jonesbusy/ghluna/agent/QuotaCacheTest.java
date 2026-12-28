package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class QuotaCacheTest {

    private final AtomicLong nanos = new AtomicLong();
    private final AtomicInteger asked = new AtomicInteger();
    private final QuotaCache cache = new QuotaCache(nanos::get);

    private Quota get(boolean fresh, Quota answer) {
        return cache.get(AgentKind.CODEX, fresh, () -> {
            asked.incrementAndGet();
            return answer;
        });
    }

    @Test
    void anAnswerIsReusedForAMinuteAndAFailureForTenSeconds() {
        get(false, new Quota.Unlimited());
        nanos.addAndGet(QuotaCache.KEPT.toNanos() - 1);
        get(false, new Quota.Unlimited());
        assertEquals(1, asked.get());
        nanos.incrementAndGet();
        get(false, QuotaRequest.SIGNED_OUT);
        assertEquals(2, asked.get());
        nanos.addAndGet(QuotaCache.UNREAD_KEPT.toNanos());
        assertEquals(new Quota.Unlimited(), get(false, new Quota.Unlimited()), "signed in since");
        get(true, new Quota.Unlimited());
        assertEquals(4, asked.get());
    }

    @Test
    void oneAskedWhileItIsReadSharesTheReading() throws Exception {
        CountDownLatch finish = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Quota> first = CompletableFuture.supplyAsync(() -> cache.get(AgentKind.CODEX, false, () -> {
            started.countDown();
            try {
                finish.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            return new Quota.Unlimited();
        }));
        started.await();
        CompletableFuture<Quota> second = new CompletableFuture<>();
        Thread waiting = Thread.ofPlatform().start(() -> second.complete(get(true, QuotaRequest.UNKNOWN)));
        // It waits for the first reading: it only ends, or asks, once that one did
        while (waiting.getState() != Thread.State.WAITING) {
            Thread.sleep(5);
        }
        finish.countDown();
        assertEquals(new Quota.Unlimited(), first.get());
        assertEquals(new Quota.Unlimited(), second.get());
        assertEquals(0, asked.get());
    }

    @Test
    void aReaderThatFailsLeavesNoOneWaiting() {
        assertEquals(QuotaRequest.REFUSED, cache.get(AgentKind.CODEX, false, () -> {
            throw new IllegalStateException();
        }));
    }
}
