package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** A failure after a long partial answer: its reason shows at any scroll, and the rows it takes are counted once. */
class AgentFailureViewTest {

    private static final String REASON = "Claude Code: the API is overloaded, try again in a few minutes";

    private static final Pattern POSITION = Pattern.compile("lines (\\d+)–(\\d+) of (\\d+)");

    private static AgentQuestion run(AppModel model) {
        return model.state().agents().runs().getLast();
    }

    private static Matcher position(String frame) {
        Matcher matcher = POSITION.matcher(frame);
        assertTrue(matcher.find(), frame);
        return matcher;
    }

    /** The answer's rows from {@code first} to {@code last}, one-based, are on screen, and the row after is not. */
    private static void showsRows(String frame, AgentQuestion run, int first, int last) {
        List<CommentText.Row> rows =
                AgentAnswerText.rows(run.answer(), AgentView.agentTextWidth(80), CommentText.Links.NONE, true);
        for (int index = first - 1; index < last; index++) {
            String text = rows.get(index).text();
            if (!text.isBlank()) {
                assertTrue(
                        Pattern.compile("│ " + Pattern.quote(text) + " ")
                                .matcher(frame)
                                .find(),
                        "row " + (index + 1) + " \"" + text + "\" is on screen\n" + frame);
            }
        }
        if (last < rows.size() && !rows.get(last).text().isBlank()) {
            assertTrue(!frame.contains("│ " + rows.get(last).text() + " "), "row " + (last + 1) + " is not\n" + frame);
        }
    }

    @Test
    void theReasonShowsAtTheEndTheViewFollows() {
        AppModel model = AgentPopupGoldenTest.failedAfterLongAnswer(REASON);

        String frame = ScreensGoldenTest.frame(model, 80, 24);

        assertTrue(frame.contains("the API is overloaded"), frame);
        Matcher at = position(frame);
        assertEquals(at.group(3), at.group(2), "the end is in sight");
        showsRows(frame, run(model), Integer.parseInt(at.group(1)), Integer.parseInt(at.group(2)));
    }

    @Test
    void atTheTopTheReasonPushesNoRowOutOfThePositionShown() {
        AppModel model = AgentPopupGoldenTest.failedAfterLongAnswer(REASON);
        model.update(Command.HOME, 10, 80, 24);

        String frame = ScreensGoldenTest.frame(model, 80, 24);

        assertTrue(frame.contains("the API is overloaded"), frame);
        Matcher at = position(frame);
        assertEquals("1", at.group(1));
        showsRows(frame, run(model), 1, Integer.parseInt(at.group(2)));
    }

    @Test
    void theModelScrollsByTheRowsTheViewShows() {
        AppModel model = AgentPopupGoldenTest.failedAfterLongAnswer(REASON);
        AgentQuestion run = run(model);
        int total = AgentAnswerText.rows(run.answer(), AgentView.agentTextWidth(80), CommentText.Links.NONE, true)
                .size();
        int visible = AgentView.agentVisibleRows(run, 80, 24);

        model.update(Command.MOVE_UP, 10, 80, 24);

        AgentPopup.Showing showing =
                (AgentPopup.Showing) model.state().agents().popup().orElseThrow();
        assertEquals(total - visible - 1, showing.scroll());
        String frame = ScreensGoldenTest.frame(model, 80, 24);
        Matcher at = position(frame);
        assertEquals(String.valueOf(total - 1), at.group(2));
        showsRows(frame, run, Integer.parseInt(at.group(1)), Integer.parseInt(at.group(2)));
    }

    @Test
    void aVeryLongReasonLeavesRoomForTheAnswer() {
        AppModel model = AgentPopupGoldenTest.failedAfterLongAnswer("overloaded ".repeat(300));
        AgentQuestion run = run(model);

        assertTrue(AgentView.agentVisibleRows(run, 80, 24) >= 10, "rows of answer at 80x24");
        String frame = ScreensGoldenTest.frame(model, 80, 24);
        Matcher at = position(frame);
        showsRows(frame, run, Integer.parseInt(at.group(1)), Integer.parseInt(at.group(2)));
        assertTrue(frame.contains("…"), "the reason is cut, and says so\n" + frame);
    }
}
