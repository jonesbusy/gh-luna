package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentFiles;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** The trust question keeps its folder, its warning and its keys on screen, whatever the folder holds. */
class AgentTrustBoundsTest {

    private static final String LONG = "a-very-long-folder-name-that-an-agent-plugin-might-use/".repeat(3);

    /** Hundreds of changed agent files with long names, some unchanged ones sorted before them, and many instructions. */
    static AppModel manyChanged() {
        Map<String, String> runnable = new TreeMap<>();
        List<String> changed = new ArrayList<>();
        for (int file = 0; file < 300; file++) {
            String name = ".claude/skills/" + LONG + "skill-" + file + ".md";
            runnable.put(name, "digest" + file);
            changed.add(name);
        }
        runnable.put(".agents/aaa-unchanged.json", "same");
        List<String> instructions = new ArrayList<>();
        for (int file = 0; file < 200; file++) {
            instructions.add(".claude/rules/" + LONG + "rule-" + file + ".md");
        }
        AgentTrust.Inspection seen = new AgentTrust.Inspection(
                CloneFixtures.CLONE,
                Optional.of("octocat/gh-luna"),
                new AgentFiles(runnable, instructions),
                true,
                changed,
                false);
        AppModel model = AgentFixtures.overview();
        AgentFixtures.lookedUp(model, AgentLookup.found(AgentFixtures.ALL, seen, false));
        return model;
    }

    private static void keepsWhatMatters(int width, int height) {
        String frame = ScreensGoldenTest.frame(manyChanged(), width, height);
        String[] rows = frame.split("\n");
        assertTrue(frame.contains("Trust this folder for coding agents again?"), frame);
        assertTrue(frame.contains("Folder"), frame);
        assertTrue(frame.contains("/work/gh-luna"), frame);
        assertTrue(frame.contains("gh-luna asks read-only"), "the warning\n" + frame);
        assertTrue(frame.contains("Trust only"), "the whole warning\n" + frame);
        // The popup's own keys, not only the status bar's
        boolean keys = false;
        for (int row = 0; row < rows.length - 1; row++) {
            keys |= rows[row].contains(" enter  trust    esc  cancel");
        }
        assertTrue(keys, "the enter/esc row inside the popup\n" + frame);
        assertTrue(frame.contains("more") || frame.contains("300 files"), "what does not fit is counted\n" + frame);
        assertFalse(frame.contains("aaa-unchanged"), "the changed files are the ones listed\n" + frame);
    }

    @Test
    void atEightyByTwentyFour() {
        keepsWhatMatters(80, 24);
    }

    @Test
    void atTheSmallestSize() {
        keepsWhatMatters(AppView.MIN_WIDTH, AppView.MIN_HEIGHT);
    }
}
