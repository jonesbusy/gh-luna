package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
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
    void anEmptyListGivesAnEmptyTree() {
        FileTree tree = FileTree.of(List.of());
        assertTrue(tree.isEmpty());
        assertTrue(tree.selected().isEmpty());
        assertEquals(tree, tree.folded().unfolded().toggled().moved(1));
    }
}
