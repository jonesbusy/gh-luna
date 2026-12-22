package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class FileFinderTest {

    private static final List<String> PATHS = List.of(
            "README.md",
            "docs/keys.md",
            "src/main/java/io/example/tui/AppModel.java",
            "src/main/java/io/example/tui/AppView.java",
            "src/main/java/io/example/tui/KeyMap.java",
            "src/test/java/io/example/tui/AppViewTest.java");

    private static List<String> found(String typed) {
        return FileFinder.find(PATHS, typed).matches().stream()
                .map(FileFinder.Match::path)
                .toList();
    }

    @Test
    void nothingTypedListsEveryFileInItsOrder() {
        assertEquals(PATHS, found(""));
        assertEquals(PATHS, found("   "));
    }

    @Test
    void aNameRanksTheFileWithThatNameFirst() {
        assertEquals(
                "src/main/java/io/example/tui/AppView.java", found("appview").getFirst());
        assertEquals("src/main/java/io/example/tui/KeyMap.java", found("KeyMap").getFirst());
    }

    @Test
    void lettersInOrderMatchAcrossTheName() {
        assertEquals("src/main/java/io/example/tui/AppModel.java", found("apmo").getFirst());
        assertEquals(
                "src/test/java/io/example/tui/AppViewTest.java", found("avt").getFirst());
    }

    @Test
    void aFolderAndANameTogetherMatchThePath() {
        assertEquals(List.of("docs/keys.md"), found("docs/keys"));
    }

    @Test
    void lettersThatAreNotThereMatchNothing() {
        assertEquals(List.of(), found("zz"));
    }

    @Test
    void theMatchedLettersAreTheOnesShown() {
        FileFinder.Match match = FileFinder.find(PATHS, "keys").matches().getFirst();
        assertEquals(List.of(5, 6, 7, 8), match.positions());
    }

    @Test
    void aHugeTreeKeepsTheBestMatchesAndCountsTheRest() {
        List<String> many =
                IntStream.range(0, 2000).mapToObj(i -> "dir/file" + i + ".txt").toList();
        FileFinder.Found found = FileFinder.find(many, "file");
        assertEquals(FileFinder.LIMIT, found.matches().size());
        assertEquals(2000, found.total());
        assertTrue(found.matches().getFirst().path().length() <= "dir/file9.txt".length());
    }
}
