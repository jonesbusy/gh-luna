package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.RunJob;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The steps of a job placed in its log, which does not name them. */
class LogStepsTest {

    private static final String DAY = "2026-12-23T11:";

    /** A job of this repository, cut down: most steps start in the second the one before ends. */
    private static final List<String> LOG = List.of(
            "\uFEFF" + DAY + "40:16.0950022Z Current runner version: '2.338.2'",
            DAY + "40:16.0965126Z ##[group]Runner Image Provisioner",
            DAY + "40:16.9808361Z ##[group]Run actions/checkout@3d3c42e",
            DAY + "40:17.0454351Z ##[group]Getting Git version info",
            DAY + "40:17.7790226Z ##[group]Removing auth",
            DAY + "40:17.8993038Z ##[group]Run actions/setup-java@d1374f8",
            DAY + "40:19.0010000Z Java 25",
            DAY + "40:19.0173086Z ##[group]Run ./mvnw -B -ntp verify",
            "a line without a time",
            DAY + "41:05.7931974Z Post job cleanup.",
            DAY + "41:05.8843809Z Post job cleanup.",
            DAY + "41:06.0382657Z Cleaning up orphan processes");

    private static final List<RunJob.Step> STEPS = List.of(
            step("Set up job", "40:16", "40:16"),
            step("Check out", "40:16", "40:17"),
            step("Set up Java 25", "40:17", "40:19"),
            step("Build and test", "40:19", "41:05"),
            skipped("Upload the reports", "41:05"),
            step("Post Set up Java 25", "41:05", "41:05"),
            step("Post Check out", "41:05", "41:06"),
            step("Complete job", "41:06", "41:06"));

    private static RunJob.Step step(String name, String start, String end) {
        return new RunJob.Step(
                1,
                name,
                Check.Outcome.PASSING,
                "success",
                Instant.parse(DAY + start + "Z"),
                Instant.parse(DAY + end + "Z"));
    }

    private static RunJob.Step skipped(String name, String at) {
        Instant time = Instant.parse(DAY + at + "Z");
        return new RunJob.Step(1, name, Check.Outcome.NEUTRAL, "skipped", time, time);
    }

    @Test
    void eachStepStartsAtItsOwnFirstLineEvenWithinOneSecond() {
        assertArrayEquals(new int[] {0, 2, 5, 7, 9, 9, 10, 11}, LogSteps.starts(LOG, STEPS, false));
    }

    @Test
    void aLogWithoutItsStartBeginsInTheStepThatWasRunning() {
        List<String> tail = LOG.subList(6, LOG.size());

        assertArrayEquals(new int[] {0, 0, 0, 1, 3, 3, 4, 5}, LogSteps.starts(tail, STEPS, true));
    }

    @Test
    void theStepsOwnNameWinsOverACommandNestedInTheStepBefore() {
        List<String> log = List.of(
                DAY + "40:10.0Z ##[group]Run ./.github/actions/setup",
                DAY + "40:12.1Z ##[group]Run echo nested",
                DAY + "40:12.5Z ##[group]Run make");
        List<RunJob.Step> steps =
                List.of(step("Run ./.github/actions/setup", "40:10", "40:12"), step("Run make", "40:12", "40:20"));

        assertArrayEquals(new int[] {0, 2}, LogSteps.starts(log, steps, false));
    }

    @Test
    void aStepThatWritesNothingTakesNoLineOfTheNextOne() {
        List<String> log = List.of(DAY + "40:10.0Z ##[group]Run make", DAY + "40:15.0Z ##[group]Run make install");
        List<RunJob.Step> steps = List.of(
                step("Build", "40:10", "40:12"), step("Quiet", "40:12", "40:14"), step("Install", "40:15", "40:16"));

        assertArrayEquals(new int[] {0, 1, 1}, LogSteps.starts(log, steps, false));
    }
}
