package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentTrust.Inspection;
import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import io.github.jonesbusy.ghluna.process.Processes;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class AgentTrustTest {

    @TempDir
    Path root;

    private Path clone;
    private Path list;
    private List<String> gitRefuses = List.of();
    private String remote = "git@github.com:octocat/gh-luna.git";

    @BeforeEach
    void plainClone() throws IOException {
        root = root.toRealPath();
        clone = root.resolve("clone");
        Files.createDirectories(clone.resolve(".git"));
        list = root.resolve("config").resolve("trusted-agents");
    }

    /** As a new run of gh-luna: it knows only what the file holds. */
    private AgentTrust trust() {
        return new AgentTrust(
                new AgentTrust.Clone() {
                    @Override
                    public List<String> untrusted(Path folder) {
                        return gitRefuses;
                    }

                    @Override
                    public List<GitHubRemotes.Remote> remotes(Path folder) {
                        return List.of(new GitHubRemotes.Remote("origin", remote));
                    }
                },
                list);
    }

    private void write(String name, String content) throws IOException {
        Path file = clone.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private void trustNow() throws IOException {
        AgentTrust trust = trust();
        trust.trust(trust.inspect(clone));
    }

    private String refusal() {
        return assertThrows(IOException.class, () -> trust().require(clone)).getMessage();
    }

    @Test
    void aPlainCloneIsAskedAboutOnceAndRemembered() throws IOException {
        Inspection first = trust().inspect(clone);
        assertFalse(first.trusted());
        assertFalse(first.known());
        assertEquals(Optional.of("octocat/gh-luna"), first.repository());
        assertEquals(new AgentFiles(Map.of(), List.of()), first.files());
        assertTrue(refusal().contains("trust it first"));

        trustNow();

        assertTrue(trust().inspect(clone).trusted());
        trust().require(clone);
    }

    @Test
    void namesTheFilesThatRunSomethingApartFromTheInstructions() throws IOException {
        for (String name : List.of(
                ".claude/settings.json",
                ".claude/hooks/deep/run.sh",
                ".github/copilot/settings.json",
                ".github/hooks/test.json",
                ".claude/worktrees/other/.claude/settings.json",
                ".claude/CLAUDE.md",
                ".claude/rules/java.md",
                ".mcp.json",
                "opencode.jsonc",
                ".opencode/plugin/x.js",
                ".opencode/node_modules/y/index.js",
                ".pi/extensions/z.ts",
                ".agents/skills/s/SKILL.md",
                "AGENTS.md",
                "CLAUDE.md",
                ".github/copilot-instructions.md",
                "src/Main.java")) {
            write(name, "x");
        }
        AgentFiles files = trust().inspect(clone).files();
        assertEquals(
                Set.of(
                        ".claude/settings.json",
                        ".claude/hooks/deep/run.sh",
                        ".github/copilot/settings.json",
                        ".github/hooks/test.json",
                        ".mcp.json",
                        "opencode.jsonc",
                        ".opencode/plugin/x.js",
                        ".pi/extensions/z.ts",
                        ".agents/skills/s/SKILL.md"),
                files.runnable().keySet());
        assertEquals(
                Set.of(
                        "AGENTS.md",
                        "CLAUDE.md",
                        ".claude/CLAUDE.md",
                        ".claude/rules/java.md",
                        ".github/copilot-instructions.md"),
                Set.copyOf(files.instructions()));
    }

    @Test
    void aFileAddedChangedOrRemovedIsNamedAndAskedAgain() throws IOException {
        write(".claude/settings.json", "{}");
        write(".mcp.json", "{}");
        trustNow();

        write(".claude/settings.json", "{\"hooks\":{}}");
        write(".pi/extensions/new.ts", "x");
        Files.delete(clone.resolve(".mcp.json"));

        Inspection now = trust().inspect(clone);
        assertFalse(now.trusted());
        assertTrue(now.known());
        assertEquals(List.of(".claude/settings.json", ".mcp.json", ".pi/extensions/new.ts"), now.changed());
        assertTrue(refusal().endsWith(": .claude/settings.json, .mcp.json, .pi/extensions/new.ts"), refusal());

        trustNow();
        assertTrue(trust().inspect(clone).trusted());
        assertEquals(1, Files.readAllLines(list).size());
    }

    @Test
    void codexSettingsInvalidateAnEarlierTrustDecision() throws IOException {
        trustNow();
        write(".codex/config.toml", "model = 'changed'");
        assertFalse(trust().inspect(clone).trusted());
    }

    @Test
    void anInstructionThatChangesIsNotAskedAgain() throws IOException {
        write("AGENTS.md", "one");
        trustNow();
        write("AGENTS.md", "two");
        write(".claude/rules/new.md", "three");
        assertTrue(trust().inspect(clone).trusted());
    }

    @Test
    void trustsWhatTheUserWasShownAndNotWhatChangedMeanwhile() throws IOException {
        AgentTrust trust = trust();
        Inspection shown = trust.inspect(clone);
        write(".claude/settings.json", "{\"hooks\":{}}");
        trust.trust(shown);
        assertFalse(trust.inspect(clone).trusted());
        assertFalse(trust().inspect(clone).trusted());
    }

    @Test
    void aFolderGitMayNotRunInIsRefusedWithTheReasonEvenWhenTrusted() throws IOException {
        trustNow();
        gitRefuses = List.of("core.fsmonitor");
        UntrustedFolderException refused = assertThrows(UntrustedFolderException.class, () -> trust().require(clone));
        assertTrue(refused.getMessage().contains("core.fsmonitor"));
    }

    @Test
    void aWorktreeIsAskedAboutOnItsOwn() throws IOException {
        trustNow();
        Path worktree = Files.createDirectory(root.resolve("clone-pr-7"));
        Files.writeString(worktree.resolve(".git"), "gitdir: ../clone/.git/worktrees/clone-pr-7");
        assertFalse(trust().inspect(worktree).trusted());
    }

    @Test
    void anotherRepositoryInTheSameFolderIsAskedAbout() throws IOException {
        trustNow();
        remote = "https://github.com/Octocat/GH-luna";
        assertTrue(trust().inspect(clone).trusted(), "the same repository by another address");
        remote = "https://github.com/someone/else";
        assertFalse(trust().inspect(clone).trusted());
        assertTrue(refusal().contains("another repository"), refusal());
    }

    @Test
    void aFolderInsideACloneIsRefused() throws IOException {
        trustNow();
        Path inner = Files.createDirectory(clone.resolve("src"));
        assertThrows(IOException.class, () -> trust().inspect(inner));
    }

    @Test
    void withoutItsLineOrWithABrokenOneItIsAskedAgain() throws IOException {
        trustNow();
        String line = Files.readString(list);
        Files.writeString(list, "not json\n[]\nnull\n{\"folder\":\"" + "x" + "\"}\n");
        assertFalse(trust().inspect(clone).trusted());
        Files.writeString(list, "not json\n" + line);
        assertTrue(trust().inspect(clone).trusted());
        Files.writeString(list, "");
        assertFalse(trust().inspect(clone).trusted());
    }

    @Test
    void trustingOneFolderKeepsTheOthers() throws IOException {
        trustNow();
        Path other = root.resolve("other");
        Files.createDirectories(other.resolve(".git"));
        AgentTrust trust = trust();
        trust.trust(trust.inspect(other));
        assertTrue(trust().inspect(clone).trusted());
        assertTrue(trust().inspect(other).trusted());
    }

    @Test
    void anAnswerThatCannotBeKeptCountsForThisRun() throws IOException {
        Files.writeString(root.resolve("config"), "a file where the folder should be");
        AgentTrust trust = trust();
        Inspection shown = trust.inspect(clone);
        assertThrows(IOException.class, () -> trust.trust(shown));
        assertTrue(trust.inspect(clone).trusted());
        assertFalse(trust().inspect(clone).trusted());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aLinkCountsWithWhatItLeadsToOutsideTheFolder() throws IOException {
        Path shared = Files.createDirectories(root.resolve("shared/hooks"));
        Path script = Files.writeString(shared.resolve("run.sh"), "one");
        Files.createDirectories(clone.resolve(".claude"));
        Files.createSymbolicLink(clone.resolve(".claude/hooks"), shared);
        Files.createSymbolicLink(clone.resolve(".mcp.json"), script);
        trustNow();
        assertTrue(trust().inspect(clone).trusted());

        Files.writeString(script, "two");
        assertEquals(
                List.of(".claude/hooks/run.sh", ".mcp.json"),
                trust().inspect(clone).changed());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aLinkThatLeadsElsewhereToTheSameContentIsAChange() throws IOException {
        Path one = Files.writeString(root.resolve("one"), "x");
        Path two = Files.writeString(root.resolve("two"), "x");
        Path link = Files.createSymbolicLink(clone.resolve(".mcp.json"), one);
        trustNow();
        Files.delete(link);
        Files.createSymbolicLink(link, two);
        assertEquals(List.of(".mcp.json"), trust().inspect(clone).changed());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aLoopABrokenLinkAndADeviceAreCountedWithoutHanging() throws IOException {
        Files.createDirectories(clone.resolve(".claude"));
        Files.createSymbolicLink(clone.resolve(".claude/loop"), clone.resolve(".claude"));
        Files.createSymbolicLink(clone.resolve(".claude/gone"), root.resolve("gone"));
        Files.createSymbolicLink(clone.resolve(".mcp.json"), Path.of("/dev/zero"));
        assertEquals(
                Set.of(".claude/loop", ".claude/gone", ".mcp.json"),
                trust().inspect(clone).files().runnable().keySet());
    }

    @Test
    void readsTheRemoteAndTheConfigOfARealClone() throws IOException {
        Path real = Files.createDirectory(root.resolve("real"));
        // No template: the user's own may hold hooks
        git(real, "init", "--quiet", "--template=");
        git(real, "remote", "add", "origin", "https://github.com/octocat/dotfiles.git");
        AgentTrust trust = new AgentTrust(new Git(), list);
        Inspection seen = trust.inspect(real);
        assertEquals(Optional.of("octocat/dotfiles"), seen.repository());
        trust.trust(seen);
        trust.require(real);

        git(real, "config", "core.fsmonitor", "./run-me");
        assertThrows(UntrustedFolderException.class, () -> trust.require(real));
    }

    private static void git(Path folder, String... arguments) throws IOException {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        Processes.Result result = Processes.run(command, Optional.of(folder), Map.of(), true, Duration.ofSeconds(20));
        assertTrue(result.ok(), result.output());
    }

    @Test
    void tooManyOrTooLargeToCheckIsRefused() throws IOException {
        write(".claude/a", "12345");
        write(".claude/b", "12345");
        assertEquals(2, AgentFiles.read(clone, 3, 10).runnable().size());
        assertThrows(IOException.class, () -> AgentFiles.read(clone, 2, 10));
        assertThrows(IOException.class, () -> AgentFiles.read(clone, 3, 9));
    }

    @Test
    void aListThatCannotBeReadIsNotWrittenOver() throws IOException {
        trustNow();
        // Not UTF-8: a line of it was broken by hand
        byte[] broken = Files.readAllBytes(list);
        broken[broken.length - 3] = (byte) 0xff;
        Files.write(list, broken);

        AgentTrust trust = trust();
        IOException unsaved = assertThrows(IOException.class, () -> trust.trust(trust.inspect(clone)));

        assertTrue(unsaved.getMessage().contains("could not be read"), unsaved.getMessage());
        assertArrayEquals(broken, Files.readAllBytes(list));
        assertTrue(trust.inspect(clone).trusted(), "it still counts for this run");
    }
}
