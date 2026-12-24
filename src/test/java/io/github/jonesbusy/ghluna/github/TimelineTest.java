package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.github.TimelineEvent.Kind;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The events of GitHub's timeline as the conversation shows them: worded, grouped, newest first. */
class TimelineTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String REPO = "octocat/gh-luna";

    private static List<TimelineEvent> events(String json) throws Exception {
        JsonNode nodes = JSON.readTree(json);
        return Timeline.events(nodes, REPO);
    }

    private static List<String> lines(List<TimelineEvent> events) {
        return events.stream().map(event -> event.actor() + " " + event.words()).toList();
    }

    @Test
    void eachEventIsWordedAsGitHubWordsItNewestFirst() throws Exception {
        List<TimelineEvent> events = events("""
                [{"event":"labeled","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:00Z","label":{"name":"bug"}},
                 {"event":"assigned","actor":{"login":"alice"},"created_at":"2026-12-01T11:00:00Z",
                  "assignee":{"login":"bob"}},
                 {"event":"referenced","actor":{"login":"bob"},"created_at":"2026-12-01T12:00:00Z",
                  "commit_id":"0123456789abcdef"},
                 {"event":"cross-referenced","actor":{"login":"carol"},"created_at":"2026-12-01T13:00:00Z",
                  "source":{"type":"issue","issue":{"number":9,"title":"Crash on start",
                   "repository":{"full_name":"octocat/gh-luna"}}}},
                 {"event":"cross-referenced","actor":{"login":"dave"},"created_at":"2026-12-01T14:00:00Z",
                  "source":{"type":"issue","issue":{"number":3,"title":"Port it",
                   "repository":{"full_name":"other/tool"}}}},
                 {"event":"renamed","actor":{"login":"alice"},"created_at":"2026-12-01T15:00:00Z",
                  "rename":{"from":"Old","to":"New"}},
                 {"event":"review_requested","actor":{"login":"alice"},"created_at":"2026-12-01T16:00:00Z",
                  "requested_reviewer":{"login":"erin"}},
                 {"event":"closed","actor":{"login":"alice"},"created_at":"2026-12-01T17:00:00Z",
                  "state_reason":"not_planned"},
                 {"event":"reopened","actor":{"login":"alice"},"created_at":"2026-12-01T18:00:00Z"},
                 {"event":"head_ref_force_pushed","actor":{"login":"bob"},"created_at":"2026-12-01T19:00:00Z"}]""");

        assertEquals(
                List.of(
                        "bob force-pushed the branch",
                        "alice reopened this",
                        "alice closed this as not planned",
                        "alice requested a review from erin",
                        "alice renamed this from “Old” to “New”",
                        "dave mentioned this in other/tool#3 Port it",
                        "carol mentioned this in #9 Crash on start",
                        "bob referenced this in commit 0123456",
                        "alice assigned bob",
                        "alice labelled bug"),
                lines(events));
        assertEquals(Kind.FORCE_PUSH, events.getFirst().kind());
        assertEquals(Instant.parse("2026-12-01T19:00:00Z"), events.getFirst().at());
    }

    @Test
    void aNewBaseIsAnEvent() throws Exception {
        List<TimelineEvent> events = events("""
                [{"event":"base_ref_changed","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:00Z"}]""");
        assertEquals(List.of("alice changed the base branch"), lines(events));
    }

    @Test
    void labelsChangedTogetherByOnePersonAreOneEvent() throws Exception {
        List<TimelineEvent> events = events("""
                [{"event":"labeled","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:00Z","label":{"name":"bug"}},
                 {"event":"labeled","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:01Z","label":{"name":"docs"}},
                 {"event":"unlabeled","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:02Z",
                  "label":{"name":"triage"}},
                 {"event":"labeled","actor":{"login":"bob"},"created_at":"2026-12-01T10:00:03Z","label":{"name":"p1"}},
                 {"event":"labeled","actor":{"login":"bob"},"created_at":"2026-12-02T10:00:00Z","label":{"name":"p2"}}]""");

        assertEquals(
                List.of("bob labelled p2", "bob labelled p1", "alice labelled bug, docs and unlabelled triage"),
                lines(events));
    }

    @Test
    void aRunOfCommitsIsOnePushAndASelfAssignmentReadsAsOne() throws Exception {
        List<TimelineEvent> events = events("""
                [{"event":"committed","sha":"aaaaaaa1111","message":"First\\n\\nbody",
                  "author":{"name":"Alice A","date":"2026-12-01T09:00:00Z"},
                  "committer":{"name":"Alice A","date":"2026-12-01T09:00:00Z"}},
                 {"event":"committed","sha":"bbbbbbb2222","message":"Second",
                  "author":{"name":"Bob B","date":"2026-12-01T09:30:00Z"},
                  "committer":{"name":"Bob B","date":"2026-12-01T09:30:00Z"}},
                 {"event":"assigned","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:00Z",
                  "assignee":{"login":"alice"}},
                 {"event":"committed","sha":"ccccccc3333","message":"Third",
                  "author":{"name":"Alice A","date":"2026-12-01T11:00:00Z"},
                  "committer":{"name":"Alice A","date":"2026-12-01T11:00:00Z"}}]""");

        assertEquals(
                List.of(
                        "Alice A pushed ccccccc Third",
                        "alice self-assigned this",
                        "Bob B pushed 2 commits, the last bbbbbbb Second"),
                lines(events));
    }

    @Test
    void theCloseOfAMergeAndWhatTheConversationShowsAreLeftOut() throws Exception {
        List<TimelineEvent> events = events("""
                [{"event":"commented","actor":{"login":"alice"},"created_at":"2026-12-01T09:00:00Z","body":"Hi"},
                 {"event":"mentioned","actor":{"login":"bob"},"created_at":"2026-12-01T09:00:00Z"},
                 {"event":"subscribed","actor":{"login":"bob"},"created_at":"2026-12-01T09:00:00Z"},
                 {"event":"reviewed","user":{"login":"carol"},"submitted_at":"2026-12-01T09:30:00Z",
                  "state":"commented","body":"Some text"},
                 {"event":"reviewed","user":{"login":"carol"},"submitted_at":"2026-12-01T09:40:00Z",
                  "state":"approved","body":null},
                 {"event":"merged","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:00Z",
                  "commit_id":"fedcba9876543"},
                 {"event":"closed","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:01Z"},
                 {"event":"head_ref_deleted","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:01Z"},
                 {"event":"some_new_event","actor":{"login":"alice"},"created_at":"2026-12-01T11:00:00Z"}]""");

        assertEquals(
                List.of("alice deleted the branch", "alice merged this in fedcba9", "carol approved these changes"),
                lines(events));
    }
}
