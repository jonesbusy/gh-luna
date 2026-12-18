package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.github.FileDiff;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LocalDiffTest {

    @Test
    void eachFileTakesItsPatchAndCounts() {
        List<FileDiff> files = LocalDiff.parse(List.of(
                "diff --git a/src/App.java b/src/App.java",
                "index 1111111..2222222 100644",
                "--- a/src/App.java",
                "+++ b/src/App.java",
                "@@ -1,2 +1,2 @@",
                " class App {",
                "-    int a;",
                "+    int b;",
                "diff --git a/old name.txt b/old name.txt",
                "deleted file mode 100644",
                "index 3333333..0000000",
                "--- a/old name.txt",
                "+++ /dev/null",
                "@@ -1 +0,0 @@",
                "-gone",
                "\\ No newline at end of file"));
        assertEquals(
                List.of(
                        new FileDiff(
                                "src/App.java",
                                "",
                                "modified",
                                1,
                                1,
                                Optional.of("@@ -1,2 +1,2 @@\n class App {\n-    int a;\n+    int b;")),
                        new FileDiff(
                                "old name.txt",
                                "",
                                "removed",
                                0,
                                1,
                                Optional.of("@@ -1 +0,0 @@\n-gone\n\\ No newline at end of file"))),
                files);
    }

    @Test
    void aRenameABinaryFileAndANewFileAreNamed() {
        List<FileDiff> files = LocalDiff.parse(List.of(
                "diff --git a/before.txt b/after.txt",
                "similarity index 100%",
                "rename from before.txt",
                "rename to after.txt",
                "diff --git a/logo.png b/logo.png",
                "new file mode 100644",
                "index 0000000..4444444",
                "Binary files /dev/null and b/logo.png differ"));
        assertEquals(
                List.of(
                        new FileDiff("after.txt", "before.txt", "renamed", 0, 0, Optional.empty()),
                        new FileDiff("logo.png", "", "added", 0, 0, Optional.empty())),
                files);
    }

    @Test
    void aWarningAmongThePatchIsLeftOut() {
        List<FileDiff> files = LocalDiff.parse(List.of(
                "warning: in the working copy of 'a.txt', LF will be replaced by CRLF",
                "diff --git a/a.txt b/a.txt",
                "--- a/a.txt",
                "+++ b/a.txt",
                "@@ -1 +1 @@",
                "-one",
                "+two",
                "warning: exhaustive rename detection was skipped"));
        assertEquals(Optional.of("@@ -1 +1 @@\n-one\n+two"), files.getFirst().patch());
    }

    @Test
    void anUntrackedFileIsAllAdded() {
        assertEquals(
                new FileDiff("notes.txt", "", "added", 2, 0, Optional.of("@@ -0,0 +1,2 @@\n+one\n+two")),
                LocalDiff.untracked("notes.txt", Optional.of("one\ntwo\n")));
        assertEquals(
                Optional.of("@@ -0,0 +1,1 @@\n+one\n\\ No newline at end of file"),
                LocalDiff.untracked("notes.txt", Optional.of("one")).patch());
        assertEquals(
                Optional.empty(),
                LocalDiff.untracked("logo.png", Optional.empty()).patch());
    }
}
