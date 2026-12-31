package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentSubject;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.agent.Quota;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.agent.TerminalBackend;
import io.github.jonesbusy.ghluna.agent.UntrustedForAgentsException;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** The agent effects off the screen's thread, with fake agents: none is ever started. */
class AgentWorkTest {

    private static final Path CLONE = Path.of("/work/gh-luna");

    /** A fake set of agents: what is installed, what the folder holds, and what asking does. */
    static class FakeTools implements AgentWork.Tools {

        Optional<TerminalBackend> backend = Optional.of(TerminalBackend.HERDR);
        Set<AgentKind> installed = Set.of(AgentKind.CLAUDE, AgentKind.PI);
        IOException inspectFailure;
        IOException trustFailure;
        final List<AgentTrust.Inspection> trusted = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger inspected = new AtomicInteger();

        @Override
        public Optional<TerminalBackend> backend() {
            return backend;
        }

        @Override
        public boolean installed(AgentKind kind) {
            return installed.contains(kind);
        }

        @Override
        public AgentTrust.Inspection inspect(Path folder) throws IOException {
            inspected.incrementAndGet();
            if (inspectFailure != null) {
                throw inspectFailure;
            }
            return AgentFixtures.firstTime();
        }

        @Override
        public void trust(AgentTrust.Inspection seen) throws IOException {
            trusted.add(seen);
            if (trustFailure != null) {
                throw trustFailure;
            }
        }

        @Override
        public void trustGit(Path folder) {
            calls.add("trust git " + folder);
        }

        @Override
        public Runnable ask(
                AgentKind kind,
                Optional<ModelChoice> model,
                Path folder,
                Optional<String> session,
                String prompt,
                Consumer<AgentEvent> events)
                throws IOException {
            throw new IOException("not expected");
        }

        IOException modelsFailure;

        @Override
        public List<ModelChoice> models(AgentKind kind, Path folder) throws IOException {
            if (modelsFailure != null) {
                throw modelsFailure;
            }
            return List.of(new ModelChoice("opus", "Opus 5.6"));
        }

        final CountDownLatch claudeAnswers = new CountDownLatch(1);

        @Override
        public Quota quota(AgentKind kind, Path folder) {
            if (kind == AgentKind.CLAUDE) {
                try {
                    claudeAnswers.await();
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            }
            return new Quota.Unlimited();
        }

        @Override
        public void open(AgentKind kind, Path folder, String session, String title) throws IOException {
            throw new IOException("Herdr refused");
        }

        // A Herdr with tabs: what it opens, what it is sent, how its agent stands, and the agent's record

        boolean tabs = true;
        boolean ready = true;
        IOException openFailure;
        IOException closeFailure;
        volatile Tab.State state = Tab.State.READY;
        volatile boolean working;
        volatile boolean unavailable;
        final AtomicLong changes = new AtomicLong(1);
        final AtomicInteger reads = new AtomicInteger();
        final AtomicInteger reading = new AtomicInteger();
        final AtomicInteger mostAtOnce = new AtomicInteger();
        volatile Duration readTakes = Duration.ZERO;
        volatile IOException sendFailure;

        /** What happens while Herdr takes a message. */
        volatile Runnable sending = () -> {};

        final LinkedBlockingQueue<Tab.Sent> sendResults = new LinkedBlockingQueue<>();
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        final List<String> sent = Collections.synchronizedList(new ArrayList<>());
        final List<Tab> closed = Collections.synchronizedList(new ArrayList<>());
        volatile Conversation conversation = Conversation.EMPTY;
        final AtomicInteger opened = new AtomicInteger();

        static final Tab TAB = new Tab("w1:p4", "term_1", "luna-1");

        @Override
        public boolean tabs() {
            return tabs;
        }

        @Override
        public Agents.Opened openTab(
                AgentKind kind,
                Optional<ModelChoice> model,
                Path folder,
                Optional<String> session,
                String title,
                boolean focus,
                Optional<AgentSubject> subject)
                throws IOException {
            calls.add("open " + session.orElse("new") + (focus ? " focus" : ""));
            if (openFailure != null) {
                throw openFailure;
            }
            int count = opened.incrementAndGet();
            state = ready ? Tab.State.READY : Tab.State.BLOCKED;
            return new Agents.Opened(
                    new Tab("w1:p" + (3 + count), "term_" + count, "luna-1"), session.orElse("s-1"), ready);
        }

        @Override
        public Tab.Sent send(Tab tab, Path folder, String text) throws IOException {
            sent.add(text);
            if (sendFailure != null) {
                throw sendFailure;
            }
            sending.run();
            Tab.Sent result = sendResults.poll();
            return result == null ? Tab.Sent.SENT : result;
        }

        volatile Tab connected;

        @Override
        public Tab checkThread(Tab tab, Path folder) {
            return connected == null ? tab : connected;
        }

        @Override
        public Tab.Look tabState(Tab tab, Path folder) throws IOException {
            if (unavailable) throw new IOException("Herdr unavailable");
            return new Tab.Look(state, working, changes.get());
        }

        @Override
        public void stopTab(AgentKind kind, Tab tab, Path folder) {
            calls.add("stop " + tab.pane());
        }

        @Override
        public boolean focusTab(Tab tab, Path folder) {
            calls.add("focus " + tab.pane());
            return state != Tab.State.GONE;
        }

        @Override
        public boolean closeTab(Tab tab, Path folder) throws IOException {
            if (closeFailure != null) {
                throw closeFailure;
            }
            closed.add(tab);
            return true;
        }

        volatile AgentTasks.Removal removal = new AgentTasks.Removal.Removed();
        volatile IOException removeFailure;
        volatile boolean gone;

        @Override
        public AgentTasks.Removal removeTask(AgentTask task, Optional<Tab> tab, boolean discard) throws IOException {
            calls.add("remove" + (discard ? " discard" : ""));
            if (removeFailure != null) {
                throw removeFailure;
            }
            return removal;
        }

        @Override
        public boolean gone(Path worktree) {
            return gone;
        }

        @Override
        public AgentWork.Record record(AgentKind kind, Path folder, String session, boolean write) {
            AtomicReference<Conversation> last = new AtomicReference<>();
            return () -> {
                mostAtOnce.accumulateAndGet(reading.incrementAndGet(), Math::max);
                reads.incrementAndGet();
                try {
                    Thread.sleep(readTakes);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                reading.decrementAndGet();
                Conversation now = conversation;
                return now.equals(last.getAndSet(now)) ? Optional.empty() : Optional.of(now);
            };
        }
    }

    @Test
    void theModelsAnswerOrSayTheyCouldNotBeRead() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded recorded = new Recorded();
        AgentWork work = new AgentWork(tools, recorded);
        work.models(3, AgentKind.CLAUDE, CLONE);
        assertEquals(
                new Models(3, AgentKind.CLAUDE, Optional.of(List.of(new ModelChoice("opus", "Opus 5.6")))),
                recorded.answers.poll(5, TimeUnit.SECONDS));
        tools.modelsFailure = new IOException("not signed in");
        work.models(4, AgentKind.CLAUDE, CLONE);
        assertEquals(new Models(4, AgentKind.CLAUDE, Optional.empty()), recorded.answers.poll(5, TimeUnit.SECONDS));
    }

    @Test
    void aSlowQuotaDoesNotHoldTheOthersBack() throws Exception {
        FakeTools tools = new FakeTools();
        Recorded recorded = new Recorded();
        new AgentWork(tools, recorded).quotas(5, List.of(AgentKind.CLAUDE, AgentKind.CODEX), CLONE);
        assertEquals(
                new QuotaRead(5, AgentKind.CODEX, new Quota.Unlimited()), recorded.answers.poll(5, TimeUnit.SECONDS));
        tools.claudeAnswers.countDown();
        assertEquals(
                new QuotaRead(5, AgentKind.CLAUDE, new Quota.Unlimited()), recorded.answers.poll(5, TimeUnit.SECONDS));
    }

    record QuotaRead(long requestId, AgentKind kind, Quota quota) {}

    record Models(long requestId, AgentKind kind, Optional<List<ModelChoice>> found) {}

    record Failed(String message) {}

    record Untrusted(TrustNeeded needed, AppModel.Effect again) {}

    record TabUntrusted(TrustNeeded needed, Optional<String> message, boolean focus) {}

    record Kept(String reason) {}

    record WorktreeGone(long runId) {}

    record Closed(Optional<String> failure) {}

    record Focused(Optional<String> failure) {}

    /** What reaches the screen, in order. */
    static final class Recorded implements AgentWork.Answers {

        final LinkedBlockingQueue<Object> answers = new LinkedBlockingQueue<>();
        final List<String> submitted = Collections.synchronizedList(new ArrayList<>());
        final List<String> uncertain = Collections.synchronizedList(new ArrayList<>());
        final List<String> settled = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger ticks = new AtomicInteger();
        final List<Boolean> working = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void found(long requestId, AgentLookup lookup) {
            answers.add(lookup);
        }

        @Override
        public void quota(long requestId, AgentKind kind, Quota quota) {
            answers.add(new QuotaRead(requestId, kind, quota));
        }

        @Override
        public void models(long requestId, AgentKind kind, Optional<List<ModelChoice>> found) {
            answers.add(new Models(requestId, kind, found));
        }

        @Override
        public void trusted(long requestId, Optional<String> unsaved) {
            answers.add(unsaved);
        }

        @Override
        public void events(long runId, List<AgentEvent> events) {
            answers.add(events);
        }

        @Override
        public void notStarted(long runId, String message) {
            answers.add(message);
        }

        @Override
        public void untrusted(long runId, TrustNeeded needed, AppModel.Effect again) {
            answers.add(new Untrusted(needed, again));
        }

        @Override
        public void tabUntrusted(long runId, TrustNeeded needed, Optional<String> message, boolean focus) {
            answers.add(new TabUntrusted(needed, message, focus));
        }

        @Override
        public void opened(long runId, Optional<String> failure) {
            answers.add(failure);
        }

        @Override
        public void checked(long requestId, Optional<String> refusal) {
            answers.add(refusal);
        }

        @Override
        public void tick() {
            ticks.incrementAndGet();
        }

        @Override
        public void tabOpened(long runId, Agents.Opened opened) {
            answers.add(opened);
        }

        @Override
        public void tabFailed(long runId, String message) {
            answers.add(new Failed(message));
        }

        @Override
        public void tabState(long runId, Tab.State state, boolean working) {
            this.working.add(working);
            answers.add(state);
        }

        @Override
        public void submitted(long runId, String message, boolean accepted) {
            submitted.add(message);
            if (!accepted) {
                uncertain.add(message);
            }
        }

        @Override
        public void settled(long runId, String message) {
            settled.add(message);
        }

        @Override
        public void recorded(long runId, Conversation conversation) {
            answers.add(conversation);
        }

        @Override
        public void tabClosed(long runId, Optional<String> failure) {
            answers.add(new Closed(failure));
        }

        @Override
        public void taskRemoved(long runId, AgentTasks.Removal removal) {
            answers.add(removal);
        }

        @Override
        public void taskKept(long runId, String reason) {
            answers.add(new Kept(reason));
        }

        @Override
        public void worktreeGone(long runId) {
            answers.add(new WorktreeGone(runId));
        }

        @Override
        public void tabFocused(long runId, Optional<String> failure) {
            answers.add(new Focused(failure));
        }

        /** The next answer of type {@code type}, past the others. */
        <T> T until(Class<T> type) throws InterruptedException {
            while (true) {
                Object answer = next();
                if (type.isInstance(answer)) {
                    return type.cast(answer);
                }
            }
        }

        Object next() throws InterruptedException {
            Object answer = answers.poll(10, TimeUnit.SECONDS);
            if (answer == null) {
                throw new AssertionError("no answer came");
            }
            return answer;
        }
    }

    @Test
    void whatKeepsAConversationFromOpeningIsSaid() throws InterruptedException {
        Recorded answers = new Recorded();
        new AgentWork(new FakeTools(), answers).open(1, AgentKind.PI, CLONE, "s1", "gh-luna pi");
        assertEquals(Optional.of("Herdr refused"), answers.next());

        FakeTools opens = new FakeTools() {
            @Override
            public void open(AgentKind kind, Path folder, String session, String title) {}
        };
        new AgentWork(opens, answers).open(1, AgentKind.PI, CLONE, "s1", "gh-luna pi");
        assertEquals(Optional.empty(), answers.next());
    }

    @Test
    void outsideABackendNothingElseIsLookedAt() {
        FakeTools tools = new FakeTools();
        tools.backend = Optional.empty();

        AgentLookup lookup = new AgentWork(tools, new Recorded()).lookup(CLONE);

        assertEquals(Optional.of(TerminalBackend.NEEDED), lookup.refusal());
        assertEquals(0, tools.inspected.get());
    }

    @Test
    void withNoAgentItSaysWhichOnesAreSupported() {
        FakeTools tools = new FakeTools();
        tools.installed = Set.of();

        AgentLookup lookup = new AgentWork(tools, new Recorded()).lookup(CLONE);

        String why = lookup.refusal().orElseThrow();
        assertTrue(
                why.contains("Claude Code") && why.contains("OpenCode") && why.contains("pi") && why.contains("Codex"),
                why);
        assertEquals(0, tools.inspected.get());
    }

    @Test
    void aFolderGitMayNotRunInCannotRunAnAgentEither() {
        FakeTools tools = new FakeTools();
        tools.inspectFailure = new UntrustedFolderException(CLONE, List.of("core.fsmonitor"));

        AgentLookup lookup = new AgentWork(tools, new Recorded()).lookup(CLONE);

        TrustNeeded git = lookup.git().orElseThrow();
        assertEquals(CLONE, git.folder());
        assertTrue(git.message().contains("core.fsmonitor"), git.message());
        assertTrue(lookup.refusal().isEmpty());
    }

    private static UntrustedForAgentsException changed() {
        return new UntrustedForAgentsException(
                AgentFixtures.inspection(true, List.of(".mcp.json"), false), "Agent files changed");
    }

    @Test
    void aFolderNoLongerTrustedIsAskedAboutWithWhatToRunAgain() throws InterruptedException {
        FakeTools tools = new FakeTools() {
            @Override
            public Runnable ask(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String prompt,
                    Consumer<AgentEvent> events)
                    throws IOException {
                throw changed();
            }

            @Override
            public void open(AgentKind kind, Path folder, String session, String title) throws IOException {
                throw changed();
            }
        };
        Recorded answers = new Recorded();
        AgentWork work = new AgentWork(tools, answers);

        work.ask(1, AgentKind.PI, Optional.empty(), CLONE, Optional.empty(), "Why?");
        Untrusted asked = answers.until(Untrusted.class);
        assertEquals(
                new AppModel.Effect.AskAgent(1, AgentKind.PI, Optional.empty(), CLONE, Optional.empty(), "Why?"),
                asked.again());
        assertEquals(changed().seen(), asked.needed().seen().orElseThrow());

        work.open(2, AgentKind.PI, CLONE, "s1", "gh-luna pi");
        assertEquals(
                new AppModel.Effect.OpenAgent(2, AgentKind.PI, CLONE, "s1", "gh-luna pi"),
                answers.until(Untrusted.class).again());
    }

    @Test
    void aTabThatNeedsTrustGivesBackItsMessageAndTheFocusAskedFor() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.openFailure = changed();
        Recorded answers = new Recorded();
        AgentWork work = new AgentWork(tools, answers);

        work.talk(1, AgentKind.PI, CLONE, Optional.of("s1"), Optional.empty(), Optional.of("More"), "t", false);
        TabUntrusted message = answers.until(TabUntrusted.class);
        assertEquals(Optional.of("More"), message.message());
        assertFalse(message.focus());

        work.talk(2, AgentKind.PI, CLONE, Optional.of("s1"), Optional.empty(), Optional.empty(), "t", true);
        TabUntrusted focus = answers.until(TabUntrusted.class);
        assertEquals(Optional.empty(), focus.message());
        assertTrue(focus.focus());
    }

    @Test
    void aMessageRefusedForTheTrustOfTheFolderIsGivenBack() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.sendFailure = new UntrustedFolderException(CLONE, List.of("core.fsmonitor"));
        Recorded answers = new Recorded();
        AgentWork work = new AgentWork(tools, answers);

        work.talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.of("Why?"), "t", false);

        TabUntrusted refused = answers.until(TabUntrusted.class);
        assertEquals(Optional.of("Why?"), refused.message());
        assertTrue(refused.needed().seen().isEmpty(), "git is asked about first");
        work.closeTab(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), "t");
    }

    @Test
    void theAgentsFoundComeInTheirOrderWithTheFolder() throws InterruptedException {
        Recorded recorded = new Recorded();
        new AgentWork(new FakeTools(), recorded).find(1, CLONE);

        AgentLookup lookup = assertInstanceOf(AgentLookup.class, recorded.next());
        assertEquals(List.of(AgentKind.CLAUDE, AgentKind.PI), lookup.installed());
        assertEquals(Optional.of(AgentFixtures.firstTime()), lookup.inspection());
    }

    @Test
    void aTrustThatCannotBeWrittenIsReportedNotFailed() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.trustFailure = new IOException("Read-only file system");
        Recorded recorded = new Recorded();
        AgentTrust.Inspection shown = AgentFixtures.firstTime();

        new AgentWork(tools, recorded).trust(2, shown);

        assertEquals(Optional.of("Read-only file system"), recorded.next());
        assertSame(shown, tools.trusted.getFirst(), "what the user was shown is trusted");
    }

    @Test
    void aFastAnswerReachesTheScreenInAFewGroupsInOrder() throws InterruptedException {
        FakeTools tools = new FakeTools() {
            @Override
            public Runnable ask(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String prompt,
                    Consumer<AgentEvent> events) {
                Thread.ofVirtual().start(() -> {
                    for (int word = 0; word < 500; word++) {
                        events.accept(new AgentEvent.TextAdded(word + " "));
                    }
                    events.accept(new AgentEvent.Done());
                });
                return () -> {};
            }
        };
        Recorded recorded = new Recorded();
        AgentWork work = new AgentWork(tools, recorded, Duration.ofMillis(200), Duration.ofSeconds(10));

        work.ask(7, AgentKind.CLAUDE, Optional.empty(), CLONE, Optional.empty(), "prompt");

        List<AgentEvent> all = new ArrayList<>();
        int groups = 0;
        while (all.isEmpty() || !(all.getLast() instanceof AgentEvent.Done)) {
            @SuppressWarnings("unchecked")
            List<AgentEvent> group = (List<AgentEvent>) recorded.next();
            all.addAll(group);
            groups++;
        }
        assertTrue(groups < 50, "500 words, " + groups + " groups");
        StringBuilder text = new StringBuilder();
        all.stream()
                .filter(AgentEvent.TextAdded.class::isInstance)
                .forEach(event -> text.append(((AgentEvent.TextAdded) event).text()));
        assertTrue(text.toString().startsWith("0 1 2 3 "), text.toString());
        assertTrue(text.toString().endsWith("498 499 "), "in order");
        assertFalse(work.running(7), "the run ended");
    }

    @Test
    void aStopPressedBeforeTheAgentFinishedStartingStopsIt() throws InterruptedException {
        CountDownLatch starting = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        FakeTools tools = new FakeTools() {
            @Override
            public Runnable ask(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String prompt,
                    Consumer<AgentEvent> events) {
                starting.countDown();
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return stopped::countDown;
            }
        };
        AgentWork work = new AgentWork(tools, new Recorded());

        work.ask(3, AgentKind.CLAUDE, Optional.empty(), CLONE, Optional.empty(), "prompt");
        assertTrue(starting.await(10, TimeUnit.SECONDS));
        work.stop(3);
        release.countDown();

        assertTrue(stopped.await(10, TimeUnit.SECONDS), "the process is stopped once it started");
    }

    @Test
    void aRunStoppedBeforeItsThreadRanNeverStarts() throws InterruptedException {
        AtomicInteger asked = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(1);
        FakeTools tools = new FakeTools() {
            @Override
            public Runnable ask(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String prompt,
                    Consumer<AgentEvent> events) {
                asked.incrementAndGet();
                return done::countDown;
            }
        };
        AgentWork work = new AgentWork(tools, new Recorded());

        work.ask(4, AgentKind.CLAUDE, Optional.empty(), CLONE, Optional.empty(), "prompt");
        work.stop(4);

        // Either it never started, or it started and was stopped at once
        assertTrue(asked.get() == 0 || done.await(10, TimeUnit.SECONDS));
    }

    @Test
    void anAgentThatCannotStartSaysWhy() throws InterruptedException {
        FakeTools tools = new FakeTools() {
            @Override
            public Runnable ask(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String prompt,
                    Consumer<AgentEvent> events)
                    throws IOException {
                throw new IOException("Agents may not run in this folder: trust it first");
            }
        };
        Recorded recorded = new Recorded();
        AgentWork work = new AgentWork(tools, recorded);

        work.ask(5, AgentKind.PI, Optional.empty(), CLONE, Optional.empty(), "prompt");

        assertEquals("Agents may not run in this folder: trust it first", recorded.next());
        assertFalse(work.running(5));
    }

    @Test
    void theScreenIsDrawnAgainWhileARunSaysNothing() throws InterruptedException {
        CountDownLatch end = new CountDownLatch(1);
        AtomicInteger stops = new AtomicInteger();
        FakeTools tools = new FakeTools() {
            @Override
            public Runnable ask(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String prompt,
                    Consumer<AgentEvent> events) {
                Thread.ofVirtual().start(() -> {
                    try {
                        end.await();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    events.accept(new AgentEvent.Done());
                });
                return stops::incrementAndGet;
            }
        };
        Recorded recorded = new Recorded();
        AgentWork work = new AgentWork(tools, recorded, Duration.ofMillis(10), Duration.ofMillis(10));

        work.ask(6, AgentKind.CLAUDE, Optional.empty(), CLONE, Optional.empty(), "prompt");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (recorded.ticks.get() < 3 && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        assertTrue(recorded.ticks.get() >= 3, "ticks while it runs");
        end.countDown();
        assertEquals(List.of(new AgentEvent.Done()), recorded.next());
        assertEquals(0, stops.get());
    }

    @Test
    void theAgentsScreenLearnsWhyNoneCanStart() throws InterruptedException {
        FakeTools outside = new FakeTools();
        outside.backend = Optional.empty();
        Recorded recorded = new Recorded();
        new AgentWork(outside, recorded).check(8);
        assertEquals(Optional.of(TerminalBackend.NEEDED), recorded.next());

        FakeTools none = new FakeTools();
        none.installed = Set.of();
        assertEquals(Optional.of(AgentWork.NONE_INSTALLED), new AgentWork(none, recorded).availability());
        assertEquals(Optional.empty(), new AgentWork(new FakeTools(), recorded).availability());
        assertEquals(0, none.inspected.get() + outside.inspected.get(), "no folder is read");
    }

    @Test
    void stoppingOneRunLeavesTheOthersRunning() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(3);
        List<Long> stopped = Collections.synchronizedList(new ArrayList<>());
        List<Consumer<AgentEvent>> outputs = Collections.synchronizedList(new ArrayList<>());
        FakeTools tools = new FakeTools() {
            @Override
            public Runnable ask(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String prompt,
                    Consumer<AgentEvent> events) {
                long id = Long.parseLong(prompt);
                outputs.add(events);
                started.countDown();
                return () -> stopped.add(id);
            }
        };
        Recorded recorded = new Recorded();
        AgentWork work = new AgentWork(tools, recorded, Duration.ofMillis(10), Duration.ofSeconds(10));

        work.ask(11, AgentKind.CLAUDE, Optional.empty(), CLONE, Optional.empty(), "11");
        work.ask(12, AgentKind.PI, Optional.empty(), CLONE, Optional.empty(), "12");
        work.ask(13, AgentKind.CLAUDE, Optional.empty(), CLONE, Optional.empty(), "13");
        assertTrue(started.await(10, TimeUnit.SECONDS));
        work.stop(12);

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (stopped.isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        assertEquals(List.of(12L), stopped);
        assertFalse(work.running(12));
        assertTrue(work.running(11) && work.running(13), "the other runs go on");
        outputs.forEach(events -> events.accept(new AgentEvent.Done()));
        for (int count = 0; count < 3; count++) {
            recorded.next();
        }
        assertFalse(work.running(11) || work.running(13));
    }

    // Conversations in tabs of Herdr

    private static final Duration QUICK = Duration.ofMillis(10);

    private static AgentWork quick(FakeTools tools, Recorded answers) {
        return new AgentWork(tools, answers, QUICK, QUICK, QUICK, QUICK, QUICK, QUICK, Duration.ofMillis(150));
    }

    @Test
    void anAgentIdleSinceAMessageIsSaidOnceAndTheMessageNeverGoesAgain() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.working = true;
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.of("what?"), "t", false);
        eventually(() -> answers.submitted.size() == 1);
        // Neither an agent at work nor one that waits for the user is idle
        Thread.sleep(400);
        assertEquals(List.of(), answers.settled);
        tools.state = Tab.State.BLOCKED;
        tools.working = false;
        Thread.sleep(400);
        assertEquals(List.of(), answers.settled);

        tools.state = Tab.State.READY;
        eventually(() -> !answers.settled.isEmpty());
        Thread.sleep(400);
        assertEquals(List.of("what?"), answers.settled);
        assertEquals(List.of("what?"), tools.sent);
        work.forget(1);
    }

    private static Conversation conversation(Conversation.Ending... endings) {
        List<Conversation.Turn> turns = new ArrayList<>();
        for (int i = 0; i < endings.length; i++) {
            turns.add(new Conversation.Turn("q" + i, "a" + i, endings[i], Optional.empty(), ""));
        }
        return new Conversation(turns, false, Optional.empty());
    }

    /** Waits for {@code done}, at most a few seconds. */
    private static void eventually(BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 500 && !done.getAsBoolean(); i++) {
            Thread.sleep(10);
        }
        assertTrue(done.getAsBoolean());
    }

    @Test
    void aFailedLookupCannotAuthorizeInputFromAnEarlierReadyState() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.unavailable = true;
        Recorded answers = new Recorded();
        quick(tools, answers)
                .talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.of("what?"), "t", false);
        answers.until(Agents.Opened.class);
        eventually(() -> tools.reads.get() >= 2);
        assertTrue(tools.sent.isEmpty());
        tools.unavailable = false;
        eventually(() -> tools.sent.size() == 1);
    }

    @Test
    void steeringDoesNotWaitForTheAgentToFinishOrWriteItsRecord() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.working = true;
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.of("Investigate"), "t", false);
        eventually(() -> answers.submitted.size() == 1);
        work.talk(
                1,
                AgentKind.PI,
                CLONE,
                Optional.of("s-1"),
                Optional.of(FakeTools.TAB),
                Optional.of("Include tests"),
                "t",
                false);
        eventually(() -> answers.submitted.size() == 2);
        assertEquals(List.of("Investigate", "Include tests"), tools.sent);
        assertEquals(List.of("open new"), tools.calls);
    }

    @Test
    void aQuestionOpensItsTabAndGoesOnceTheAgentTakesIt() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        quick(tools, answers)
                .talk(
                        1,
                        AgentKind.CLAUDE,
                        CLONE,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of("what?"),
                        "gh-luna Claude Code",
                        false);

        Agents.Opened opened = answers.until(Agents.Opened.class);
        assertEquals("s-1", opened.session());
        eventually(() -> tools.sent.size() == 1);
        Thread.sleep(100);
        assertEquals(List.of("what?"), tools.sent);
        assertEquals(List.of("open new"), tools.calls);
    }

    @Test
    void theEndOfTheWorkIsSaidEvenWhenItCameWhileHerdrDidNotAnswer() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.working = true;
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(
                1,
                AgentKind.CLAUDE,
                CLONE,
                Optional.of("s-1"),
                Optional.of(FakeTools.TAB),
                Optional.empty(),
                "t",
                false);
        eventually(() -> answers.working.equals(List.of(true)));

        tools.unavailable = true;
        int reads = tools.reads.get();
        eventually(() -> tools.reads.get() > reads + 2);
        tools.working = false;
        tools.unavailable = false;
        eventually(() -> answers.working.equals(List.of(true, false)));
        work.forget(1);
    }

    @Test
    void aPendingThreadCanBeFocusedAndCancelledBeforeApproval() throws InterruptedException {
        for (boolean cancel : List.of(false, true)) {
            FakeTools tools = new FakeTools();
            Recorded answers = new Recorded();
            AgentWork work = quick(tools, answers);
            Tab pending = new Tab("w1:p4", "term_1", "luna-1", Optional.of("token"), Optional.empty(), true);
            tools.state = Tab.State.BLOCKED;
            work.talk(
                    1, AgentKind.CODEX, CLONE, Optional.empty(), Optional.of(pending), Optional.of("what?"), "t", true);
            eventually(() -> tools.calls.contains("focus w1:p4"));
            assertTrue(tools.sent.isEmpty());
            assertEquals(0, tools.reads.get());
            if (cancel) work.stopTab(1);
            tools.connected = new Tab("w1:p4", "term_1", "luna-1", Optional.of("updated"), Optional.of("thread"));
            assertEquals("thread", answers.until(Agents.Opened.class).session());
            tools.state = Tab.State.READY;
            eventually(() -> tools.reads.get() > 0 && (cancel || !tools.sent.isEmpty()));
            assertEquals(cancel ? List.of() : List.of("what?"), tools.sent);
            assertFalse(tools.calls.contains("stop w1:p4"));
            work.forget(1);
        }
    }

    @Test
    void theResolvedThreadReachesTheScreenEvenIfItsFirstLookupFails() throws InterruptedException {
        FakeTools tools = new FakeTools() {
            @Override
            public Tab.Look tabState(Tab tab, Path folder) throws IOException {
                if (!tab.awaitingThread() && reads.get() == 0) throw new IOException("Herdr unavailable");
                return super.tabState(tab, folder);
            }
        };
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        Tab pending = new Tab("w1:p4", "term_1", "luna-1", Optional.of("token"), Optional.empty(), true);
        tools.connected = new Tab("w1:p4", "term_1", "luna-1", Optional.of("updated"), Optional.of("thread"));
        work.talk(1, AgentKind.CODEX, CLONE, Optional.empty(), Optional.of(pending), Optional.of("what?"), "t", false);
        assertEquals(new Agents.Opened(tools.connected, "thread", false), answers.next());
        assertEquals("Herdr unavailable", answers.until(Failed.class).message());
        assertEquals(Tab.State.READY, answers.until(Tab.State.class));
        assertTrue(tools.sent.isEmpty());
        work.forget(1);
    }

    @Test
    void aRefusedCloseKeepsWatchingEvenBeforeCodexHasAThread() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        Tab pending = new Tab("w1:p4", "term_1", "luna-1", Optional.of("token"), Optional.empty(), true);
        tools.state = Tab.State.BLOCKED;
        work.talk(1, AgentKind.CODEX, CLONE, Optional.empty(), Optional.of(pending), Optional.empty(), "t", false);
        answers.until(Tab.State.class);
        work.closeTab(1, AgentKind.CODEX, CLONE, Optional.empty(), Optional.of(pending), "t");
        assertEquals(Optional.of(AgentTasks.BUSY), answers.until(Closed.class).failure());
        assertTrue(work.watching(1));
        tools.connected = new Tab("w1:p4", "term_1", "luna-1", Optional.of("updated"), Optional.of("thread"));
        assertEquals("thread", answers.until(Agents.Opened.class).session());
        assertTrue(tools.sent.isEmpty());
        work.forget(1);
    }

    @Test
    void anAgentThatAsksTheUserFirstGetsTheQuestionOnlyOnceAnswered() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.ready = false;
        Recorded answers = new Recorded();
        quick(tools, answers)
                .talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.of("what?"), "t", false);

        assertFalse(answers.until(Agents.Opened.class).ready());
        Thread.sleep(100);
        assertEquals(List.of(), tools.sent);
        tools.state = Tab.State.READY;
        assertEquals(Tab.State.READY, answers.until(Tab.State.class));
        eventually(() -> tools.sent.size() == 1);
    }

    /** Herdr reported a prompt stalled that pi took and answered: only the record says what arrived. */
    @Test
    void aMessageIsSentOnceWhateverHerdrSaysAfter() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.of("what?"), "t", false);
        eventually(() -> tools.sent.size() == 1);
        tools.state = Tab.State.STARTING;
        Thread.sleep(50);
        tools.state = Tab.State.READY;
        Thread.sleep(100);
        assertEquals(List.of("what?"), tools.sent);
    }

    @Test
    void aMessageRefusedBeforeItWasTypedGoesOnceTheAgentIsFree() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.sendResults.add(Tab.Sent.BLOCKED);
        Recorded answers = new Recorded();
        quick(tools, answers)
                .talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.of("what?"), "t", false);
        eventually(() -> tools.sent.size() == 2);
        Thread.sleep(100);
        assertEquals(List.of("what?", "what?"), tools.sent);
    }

    @Test
    void aMessageThatMayHaveArrivedNeverGoesAgainAndSettles() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.sendResults.add(Tab.Sent.UNCERTAIN);
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.of("what?"), "t", false);
        eventually(() -> !answers.settled.isEmpty());
        assertEquals(List.of("what?"), answers.uncertain);
        assertEquals(List.of("what?"), tools.sent);
        work.forget(1);
    }

    @Test
    void lostTrustStopsAMessageAndItDoesNotGoOnceTrustedAgain() throws InterruptedException {
        for (Tab tab : List.of(FakeTools.TAB, TASK)) {
            FakeTools tools = new FakeTools();
            tools.sendFailure = new IOException("Agents may not run in this folder: trust it first");
            Recorded answers = new Recorded();
            AgentWork work = quick(tools, answers);
            work.talk(1, AgentKind.PI, CLONE, Optional.of("s-1"), Optional.of(tab), Optional.of("more"), "t", false);
            assertEquals(
                    "Agents may not run in this folder: trust it first",
                    answers.until(Failed.class).message());
            tools.sendFailure = null;
            Thread.sleep(100);
            assertEquals(List.of("more"), tools.sent, "tried once");
            assertEquals(List.of(), answers.submitted);
            work.forget(1);
        }
    }

    @Test
    void aMessageTypedWhileAStoppedOneIsOnItsWayStillGoes() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        tools.sending = () -> {
            tools.sending = () -> {};
            work.stopTab(1);
            work.talk(
                    1,
                    AgentKind.PI,
                    CLONE,
                    Optional.of("s-1"),
                    Optional.of(FakeTools.TAB),
                    Optional.of("second"),
                    "t",
                    false);
        };
        work.talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.of("first"), "t", false);
        eventually(() -> answers.submitted.size() == 2);
        assertEquals(List.of("first", "second"), tools.sent);
        work.forget(1);
    }

    @Test
    void theRecordReachesTheScreenWhenItChangesOnly() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        quick(tools, answers)
                .talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        assertEquals(Conversation.EMPTY, answers.until(Conversation.class));
        tools.conversation = conversation(Conversation.Ending.ANSWERING);
        assertEquals(tools.conversation, answers.until(Conversation.class));
        // A message typed in the tab, and its answer
        tools.conversation = conversation(Conversation.Ending.DONE, Conversation.Ending.DONE);
        assertEquals(tools.conversation, answers.until(Conversation.class));
        Thread.sleep(100);
        assertFalse(answers.answers.stream().anyMatch(Conversation.class::isInstance));
    }

    @Test
    void aTabTheUserClosedIsSaidAndOpensAgainOnTheConversationForTheNextMessage() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        answers.until(Agents.Opened.class);
        tools.state = Tab.State.GONE;
        assertEquals(Tab.State.GONE, answers.until(Tab.State.class));
        eventually(() -> !work.watching(1));

        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.of("s-1"), Optional.empty(), Optional.of("more"), "t", false);
        assertEquals("w1:p5", answers.until(Agents.Opened.class).tab().pane());
        eventually(() -> tools.sent.equals(List.of("more")));
        assertEquals(List.of("open new", "open s-1"), tools.calls);
    }

    @Test
    void aWorktreeRefusedLeavesItsTabWatchedAndOneRemovedDoesNot() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        AgentTask task = AgentTask.plan(
                new RepoRef("octo", "repo"),
                CLONE,
                AgentKind.CLAUDE,
                "",
                new WorktreeFolders(CLONE.resolveSibling("worktrees")));
        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        answers.until(Agents.Opened.class);
        tools.removal = new AgentTasks.Removal.Uncommitted(List.of("a"));
        work.removeTask(1, task, Optional.empty(), false);
        assertEquals(tools.removal, answers.until(AgentTasks.Removal.class));
        tools.removeFailure = new IOException("locked");
        work.removeTask(1, task, Optional.empty(), false);
        assertEquals("locked", answers.until(Kept.class).reason());
        assertTrue(work.watching(1));
        tools.removeFailure = null;
        tools.removal = new AgentTasks.Removal.Removed();
        work.removeTask(1, task, Optional.empty(), true);
        answers.until(AgentTasks.Removal.Removed.class);
        assertFalse(work.watching(1));
        assertTrue(tools.calls.contains("remove discard"));
    }

    @Test
    void aWorktreeRemovedFromHerdrIsSaidBeforeItsTabIsGone() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        Tab owned = new Tab("w1:p4", "term_1", "luna-1", Optional.of("W1.x"));
        work.talk(7, AgentKind.CLAUDE, CLONE, Optional.of("s"), Optional.of(owned), Optional.empty(), "t", false);
        assertEquals(Tab.State.READY, answers.until(Tab.State.class));
        tools.gone = true;
        tools.state = Tab.State.GONE;
        assertEquals(new WorktreeGone(7), answers.until(WorktreeGone.class));
        assertEquals(Tab.State.GONE, answers.until(Tab.State.class));

        work.checkWorktrees(Map.of(9L, CLONE));
        assertEquals(new WorktreeGone(9), answers.until(WorktreeGone.class));
    }

    @Test
    void closingClosesTheTabItOpenedAndStopsWatching() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        Tab tab = answers.until(Agents.Opened.class).tab();

        work.closeTab(1, AgentKind.CLAUDE, CLONE, Optional.of("s-1"), Optional.of(tab), "t");

        assertEquals(Optional.empty(), answers.until(Closed.class).failure());
        assertEquals(List.of(tab), tools.closed);
        assertFalse(work.watching(1));
    }

    @Test
    void aTabThatDoesNotCloseKeepsBeingWatched() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.closeFailure = new IOException("Herdr refused: server unavailable");
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        Tab tab = answers.until(Agents.Opened.class).tab();

        work.closeTab(1, AgentKind.CLAUDE, CLONE, Optional.of("s-1"), Optional.of(tab), "t");

        assertEquals(
                Optional.of("Herdr refused: server unavailable"),
                answers.until(Closed.class).failure());
        assertTrue(work.watching(1));
        assertEquals(List.of("open new"), tools.calls);
    }

    @Test
    void aStopPressesEscapeOnlyWhileTheAgentAnswersAndDropsWhatWaits() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.ready = false;
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.of("what?"), "t", false);
        answers.until(Agents.Opened.class);
        // Asking the user something: Escape would answer it for the user
        work.stopTab(1);
        tools.state = Tab.State.READY;
        Thread.sleep(100);
        assertEquals(List.of(), tools.sent);
        assertEquals(List.of("open new"), tools.calls);

        tools.conversation = conversation(Conversation.Ending.ANSWERING);
        while (!answers.until(Conversation.class).answering()) {
            // the record read before the answer started
        }
        work.stopTab(1);
        eventually(() -> tools.calls.contains("stop w1:p4"));
    }

    @Test
    void tGoesToTheTabAndOpensItAgainWhenItWasClosed() throws InterruptedException {
        FakeTools tools = new FakeTools();
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        answers.until(Agents.Opened.class);
        work.talk(1, AgentKind.PI, CLONE, Optional.of("s-1"), Optional.empty(), Optional.empty(), "t", true);
        assertEquals(Optional.empty(), answers.until(Focused.class).failure());
        assertTrue(tools.calls.contains("focus w1:p4"));
    }

    @Test
    void aConversationAnsweredByAnAgentThatIsNotReadOnlyGetsNothingMore() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.conversation = new Conversation(List.of(), false, Optional.of("OpenCode answered as its agent build"));
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.OPENCODE, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        answers.until(Conversation.class);
        work.talk(1, AgentKind.OPENCODE, CLONE, Optional.of("s-1"), Optional.empty(), Optional.of("hi"), "t", false);
        assertEquals(
                "OpenCode answered as its agent build",
                answers.until(Failed.class).message());
        assertEquals(List.of(), tools.sent);
    }

    /** The watch of an OpenCode conversation, whose record is a process each time, looked at every 10 ms. */
    private static void openCode(FakeTools tools, Recorded answers, Duration gap, Duration backstop)
            throws InterruptedException {
        new AgentWork(tools, answers, QUICK, QUICK, QUICK, QUICK, gap, backstop, AgentWork.SETTLED)
                .talk(1, AgentKind.OPENCODE, CLONE, Optional.of("s-1"), Optional.empty(), Optional.empty(), "t", false);
        answers.until(Conversation.class);
    }

    @Test
    void anIdleOpenCodeConversationIsExportedOnlyWhenHerdrSaysSomethingHappened() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.conversation = conversation(Conversation.Ending.DONE);
        Recorded answers = new Recorded();
        openCode(tools, answers, QUICK, Duration.ofMinutes(1));
        Thread.sleep(300);
        assertEquals(1, tools.reads.get());

        // Typed in the tab: Herdr's counter moves, and what was typed shows
        tools.conversation = conversation(Conversation.Ending.DONE, Conversation.Ending.DONE);
        tools.changes.incrementAndGet();
        assertEquals(tools.conversation, answers.until(Conversation.class));
        Thread.sleep(300);
        assertEquals(2, tools.reads.get());
    }

    @Test
    void anIdleOpenCodeConversationIsStillExportedNowAndThen() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.conversation = conversation(Conversation.Ending.DONE);
        Recorded answers = new Recorded();
        openCode(tools, answers, QUICK, Duration.ofMillis(200));
        tools.conversation = conversation(Conversation.Ending.DONE, Conversation.Ending.DONE);
        assertEquals(tools.conversation, answers.until(Conversation.class));
        assertEquals(2, tools.reads.get());
    }

    @Test
    void whileOpenCodeAnswersItsExportsKeepTheirDistance() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.conversation = conversation(Conversation.Ending.ANSWERING);
        tools.working = true;
        openCode(tools, new Recorded(), Duration.ofMillis(200), Duration.ofMinutes(1));
        Thread.sleep(1100);
        int reads = tools.reads.get();
        assertTrue(reads >= 3 && reads <= 7, reads + " exports in 1.1 s, 200 ms apart");
    }

    /** One left unfinished by an agent that died says it answers for ever. */
    @Test
    void anAnswerThatNeverEndsIsNotExportedForEver() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.conversation = conversation(Conversation.Ending.ANSWERING);
        openCode(tools, new Recorded(), QUICK, Duration.ofMillis(400));
        Thread.sleep(700);
        int reads = tools.reads.get();
        Thread.sleep(600);
        assertTrue(tools.reads.get() - reads <= 2, "exports go on: " + (tools.reads.get() - reads));
    }

    @Test
    void twoExportsOfOneConversationNeverOverlapNotEvenInAnotherWatch() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.conversation = conversation(Conversation.Ending.ANSWERING);
        tools.working = true;
        tools.closeFailure = new IOException("Herdr refused: server unavailable");
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.OPENCODE, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        Tab tab = answers.until(Agents.Opened.class).tab();
        answers.until(Conversation.class);
        tools.readTakes = Duration.ofMillis(300);
        eventually(() -> tools.reading.get() == 1);

        // Delete that fails: a new watch starts while the export of the one before still runs
        work.closeTab(1, AgentKind.OPENCODE, CLONE, Optional.of("s-1"), Optional.of(tab), "t");
        answers.until(Closed.class);
        int reads = tools.reads.get();
        eventually(() -> tools.reads.get() >= reads + 2);
        assertEquals(1, tools.mostAtOnce.get());
    }

    @Test
    void aTabThatDidNotCloseStillShowsWhatIsSaidInIt() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.closeFailure = new IOException("Herdr refused: server unavailable");
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.empty(), Optional.empty(), Optional.empty(), "t", false);
        Tab tab = answers.until(Agents.Opened.class).tab();
        work.closeTab(1, AgentKind.CLAUDE, CLONE, Optional.of("s-1"), Optional.of(tab), "t");
        answers.until(Closed.class);

        tools.conversation = conversation(Conversation.Ending.DONE);
        Conversation shown = answers.until(Conversation.class);
        while (!shown.equals(tools.conversation)) {
            shown = answers.until(Conversation.class);
        }
    }

    @Test
    void theEndOfAnOpenCodeAnswerShowsWhenItsTabCloses() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.conversation = conversation(Conversation.Ending.ANSWERING);
        Recorded answers = new Recorded();
        openCode(tools, answers, Duration.ofMillis(300), Duration.ofMinutes(1));
        tools.conversation = conversation(Conversation.Ending.DONE);
        tools.state = Tab.State.GONE;
        assertEquals(tools.conversation, answers.until(Conversation.class));
        assertEquals(Tab.State.GONE, answers.until(Tab.State.class));
    }

    @Test
    void aTabThatDoesNotOpenSaysWhy() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.openFailure = new IOException("Agents may not run in this folder: trust it first");
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.talk(1, AgentKind.PI, CLONE, Optional.empty(), Optional.empty(), Optional.of("q"), "t", false);
        assertEquals(
                "Agents may not run in this folder: trust it first",
                answers.until(Failed.class).message());
        eventually(() -> !work.watching(1));
        assertEquals(List.of(), tools.sent);
    }

    @Test
    void aFreshWorkingStateProtectsATabFromAStaleClose() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.working = true;
        Recorded answers = new Recorded();
        AgentWork work = quick(tools, answers);
        work.closeTab(1, AgentKind.CLAUDE, CLONE, Optional.of("s-1"), Optional.of(FakeTools.TAB), "t");
        assertTrue(answers.until(Closed.class).failure().isPresent());
        assertTrue(tools.closed.isEmpty());
    }

    @Test
    void aFailedLookupDoesNotKeepExportingAnIdleConversationAsWorking() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.working = true;
        tools.conversation = conversation(Conversation.Ending.DONE);
        openCode(tools, new Recorded(), QUICK, Duration.ofMinutes(1));
        tools.unavailable = true;
        Thread.sleep(100);
        int reads = tools.reads.get();
        Thread.sleep(200);
        assertEquals(reads, tools.reads.get());
    }

    private static final Tab TASK = new Tab("w1:p9", "term_9", "luna-9", Optional.of("token"));

    private static void watchTask(AgentWork work, Optional<String> message) {
        work.talk(1, AgentKind.CLAUDE, CLONE, Optional.of("s-1"), Optional.of(TASK), message, "t", false);
    }

    @Test
    void aWriteTaskHerdrLostForAMomentIsTakenUpAgain() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.unavailable = true;
        Recorded answers = new Recorded();
        watchTask(quick(tools, answers), Optional.empty());
        assertEquals("Herdr unavailable", answers.until(Failed.class).message());
        int reads = tools.reads.get();
        eventually(() -> tools.reads.get() >= reads + 5);
        assertFalse(answers.answers.stream().anyMatch(Failed.class::isInstance), "said once");

        tools.unavailable = false;
        Agents.Opened again = answers.until(Agents.Opened.class);
        assertEquals(new Agents.Opened(TASK, "s-1", true), again);
        assertEquals(List.of(), tools.calls, "the tab is the same one");
    }

    @Test
    void aMessageDroppedWhileHerdrWasLostStaysSaid() throws InterruptedException {
        FakeTools tools = new FakeTools();
        tools.unavailable = true;
        Recorded answers = new Recorded();
        watchTask(quick(tools, answers), Optional.of("Run the tests"));
        answers.until(Failed.class);
        tools.unavailable = false;
        answers.until(Tab.State.class);
        Thread.sleep(100);
        assertFalse(answers.answers.stream().anyMatch(Agents.Opened.class::isInstance));
        assertEquals(List.of(), tools.sent, "never sent later on its own");
    }

    @Test
    void aFolderDeletedSinceIsSaidInWords() {
        FakeTools tools = new FakeTools();
        tools.inspectFailure = new NoSuchFileException(CLONE.toString());
        String why =
                new AgentWork(tools, new Recorded()).lookup(CLONE).refusal().orElseThrow();
        assertEquals("This folder is gone, so no agent can run in it: " + CLONE, why);
    }
}
