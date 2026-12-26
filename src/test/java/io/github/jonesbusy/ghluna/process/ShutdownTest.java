package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Use the test JVM as a portable process tree, including on Windows. */
class ShutdownTest {
    public static class Tree {
        static List<String> command(String role) throws Exception {
            String java = ProcessHandle.current().info().command().orElseThrow();
            Path classes = Path.of(Tree.class
                    .getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI());
            return List.of(java, "-cp", classes.toString(), Tree.class.getName(), role);
        }

        public static void main(String[] args) throws Exception {
            if (args[0].equals("parent")) {
                Process child = new ProcessBuilder(command("child")).start();
                System.out.println(child.pid());
                child.waitFor();
            } else Thread.sleep(30000);
        }
    }

    @Test
    void shutdownStopsLocalDescendants(@TempDir Path folder) throws Exception {
        var lines = new LinkedBlockingQueue<String>();
        var command = LiveCommand.start(
                new LiveCommand.Request(
                        Tree.command("parent"), folder, Map.of(), _ -> false, "", Duration.ofSeconds(30)),
                lines::add);
        String pid;
        try {
            pid = lines.poll(10, TimeUnit.SECONDS);
        } finally {
            LiveCommand.stopAll();
        }
        assertNotNull(pid);
        assertEquals(LiveCommand.End.STOPPED, command.await().end());
        var child = ProcessHandle.of(Long.parseLong(pid));
        if (child.isPresent()) child.get().onExit().get(5, TimeUnit.SECONDS);
        assertFalse(child.map(ProcessHandle::isAlive).orElse(false));
    }
}
