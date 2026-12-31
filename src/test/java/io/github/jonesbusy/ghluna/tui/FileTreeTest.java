package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FileTreeTest {

    private static final List<String> PATHS =
            List.of("README.md", "src/main/App.java", "src/main/Util.java", "src/test/AppTest.java", "pom.xml");

    private static List<String> visible(FileTree tree) {
        return tree.rows().stream().map(row -> row.node().path()).toList();
    }

    private static String selected(FileTree tree) {
        return tree.selected().orElseThrow().node().path();
    }

    @Test
    void aBackgroundReadKeepsTheLatestCursorOpenFoldersAndMarks() {
        var replacement = FileTree.of(List.of("docs/index.md", "src/main/App.java", "src/test/AppTest.java"));
        var selected = FileTree.of(PATHS).unfolded().moved(1).toggledMark(Set.of("src/main/App.java"));
        var refreshed = selected.withRoot(replacement.root());
        assertEquals("src/main", selected(refreshed));
        assertEquals(Set.of("src/main/App.java"), refreshed.marked());
        assertEquals(selected.expanded(), refreshed.expanded());
    }

    @Test
    void showsTheTopLevelFoldersFirstThenFilesByName() {
        assertEquals(List.of("src", "README.md", "pom.xml"), visible(FileTree.of(PATHS)));
    }

    @Test
    void rightOpensAFolderThenMovesIntoIt() {
        FileTree tree = FileTree.of(PATHS).unfolded();
        assertEquals(List.of("src", "src/main", "src/test", "README.md", "pom.xml"), visible(tree));
        assertEquals("src", selected(tree));
        assertEquals("src/main", selected(tree.unfolded()));
    }

    @Test
    void leftClosesAnOpenFolderOrMovesToItsParent() {
        FileTree tree = FileTree.of(PATHS).unfolded().unfolded().unfolded();
        assertEquals("src/main", selected(tree));
        FileTree child = tree.moved(1);
        assertEquals("src/main/App.java", selected(child));
        assertEquals("src/main", selected(child.folded()));
        FileTree closed = child.folded().folded();
        assertEquals(List.of("src", "src/main", "src/test", "README.md", "pom.xml"), visible(closed));
    }

    @Test
    void enterTogglesAFolderAndLeavesAFileAlone() {
        FileTree tree = FileTree.of(PATHS);
        FileTree opened = tree.toggled();
        assertEquals(5, opened.rows().size());
        assertEquals(3, opened.toggled().rows().size());
        FileTree onFile = tree.moved(1);
        assertEquals(onFile, onFile.toggled());
    }

    @Test
    void theCursorStaysInsideTheRows() {
        FileTree tree = FileTree.of(PATHS);
        assertEquals("src", selected(tree.moved(-5)));
        assertEquals("pom.xml", selected(tree.moved(50)));
    }

    @Test
    void newPathsKeepTheOpenFolders() {
        FileTree tree = FileTree.of(PATHS).unfolded().withPaths(List.of("src/new/File.java", "src/main/App.java"));
        assertEquals(List.of("src", "src/main", "src/new"), visible(tree));
    }

    @Test
    void newPathsKeepTheCursorOnItsFileAndOnItsRowOnceTheFileIsGone() {
        FileTree onPom = FileTree.of(PATHS).moved(2);
        assertEquals("pom.xml", selected(onPom));

        // A file deleted above the cursor must not move it to another file, which Enter or e would then open
        FileTree fewer = onPom.withPaths(List.of("src/main/App.java", "pom.xml"));
        assertEquals("pom.xml", selected(fewer));

        FileTree gone = fewer.withPaths(List.of("src/main/App.java", "README.md"));
        assertEquals("README.md", selected(gone));
    }

    @Test
    void anEmptyListGivesAnEmptyTree() {
        FileTree tree = FileTree.of(List.of());
        assertTrue(tree.isEmpty());
        assertTrue(tree.selected().isEmpty());
        assertEquals(tree, tree.folded().unfolded().toggled().moved(1));
    }

    @Test
    void spaceMarksAChangedFileOrEveryChangedFileOfAFolder() {
        Set<String> changed = Set.of("src/main/App.java", "src/test/AppTest.java", "README.md");
        FileTree tree = FileTree.of(PATHS);
        // The cursor is on src: its two changed files are marked, then unmarked
        FileTree marked = tree.toggledMark(changed);
        assertEquals(List.of("src/main/App.java", "src/test/AppTest.java"), marked.markedAmong(changed));
        assertEquals(List.of(), marked.toggledMark(changed).markedAmong(changed));

        FileTree readme = tree.moved(1).toggledMark(changed);
        assertEquals(List.of("README.md"), readme.markedAmong(changed));
        // A file without a change is never marked
        FileTree pom = tree.moved(2);
        assertEquals(pom, pom.toggledMark(changed));
        // A file committed elsewhere drops out of the marks
        assertEquals(List.of(), readme.markedAmong(Set.of("pom.xml")));
        assertEquals(Set.of(), readme.withoutMarks().marked());
    }

    @Test
    void pathsListEveryFileInTheTreesOrder() {
        assertEquals(
                List.of("src/main/App.java", "src/main/Util.java", "src/test/AppTest.java", "README.md", "pom.xml"),
                FileTree.of(PATHS).paths());
    }

    @Test
    void revealedOpensTheFoldersOfAFileAndPutsTheCursorOnIt() {
        FileTree tree = FileTree.of(PATHS).revealed("src/test/AppTest.java");
        assertEquals("src/test/AppTest.java", selected(tree));
        assertEquals(
                List.of("src", "src/main", "src/test", "src/test/AppTest.java", "README.md", "pom.xml"), visible(tree));
        FileTree unknown = FileTree.of(PATHS).revealed("nowhere/else.txt");
        assertEquals(FileTree.of(PATHS), unknown);
    }

    @Test
    void collapsedAllClosesEveryFolderAndKeepsTheCursorOnItsTopFolder() {
        FileTree tree = FileTree.of(PATHS).revealed("src/main/Util.java").collapsedAll();
        assertEquals(List.of("src", "README.md", "pom.xml"), visible(tree));
        assertEquals("src", selected(tree));
        FileTree onFile = FileTree.of(PATHS).moved(2).collapsedAll();
        assertEquals("pom.xml", selected(onFile));
    }
}
