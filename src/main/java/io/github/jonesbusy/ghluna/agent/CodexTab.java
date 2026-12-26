package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Codex's own interface, held to what gh-luna's {@code exec} runs may do. It has no {@code --ignore-user-config} nor
 * {@code --ignore-rules}, and no option that names a new thread: each is made up for here. Checked with Codex 0.180.0.
 */
final class CodexTab {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The permission profile of its turns. */
    static final String PROFILE = "gh-luna";

    /** The title shows the activity, which Herdr reads, then the thread, which {@link #thread} reads. */
    static final String TITLE_SETTING = "tui.terminal_title=[\"spinner\",\"thread-id\",\"thread\"]";

    /** The interface's own server of tools, which would let the model message the user's other, writable threads. */
    private static final String OWN_SERVER = "codex_tui";

    /** Codex cuts the id in its title: these characters are left, more than enough to tell two threads apart. */
    private static final int CUT_ID = 29;

    private static final Pattern THREAD =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    /** The first id of the title is the item {@code thread-id}: the thread's name, which comes after, may hold others. */
    private static final Pattern TITLE = Pattern.compile("(" + THREAD.pattern() + "|[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-"
            + "[0-9a-f]{5}(?=\\.\\.\\.))(?:\\.\\.\\.)?(?: \\| (.*))?");

    private CodexTab() {}

    /**
     * The arguments of the interface in {@code folder}, on a new thread or on {@code session}.
     *
     * <ul>
     *   <li>The permission profile is read-only and denies Codex's own credentials. The denial does more than hide them:
     *       a rule of the user's that allows a command takes it out of the sandbox, unless the profile denies a read.
     *   <li>The folder is not trusted by Codex, so the repository's own {@code .codex} is not read.
     *   <li>{@code --no-daemon}: a shared server may have been started with other settings.
     *   <li>The title shows the activity, which Herdr reads, then the thread.
     * </ul>
     *
     * @param home Codex's folder of settings and credentials
     * @param servers the user's MCP servers, each turned off: an empty table would only be merged with theirs
     */
    static List<String> arguments(Path folder, Path home, List<String> servers, Optional<String> session) {
        List<String> all = new ArrayList<>();
        session.ifPresent(_ -> all.add("resume"));
        all.add("--no-daemon");
        all.addAll(closed(folder));
        for (String setting : List.of(
                "default_permissions=" + quoted(PROFILE),
                "permissions={" + quoted(PROFILE) + "={filesystem={\":root\"=\"read\","
                        + quoted(home.resolve("auth.json").toString()) + "=\"deny\"}}}",
                "approval_policy=\"never\"",
                "web_search=\"disabled\"",
                "agents.enabled=false",
                "notify=[]",
                "check_for_update_on_startup=false",
                "mcp_servers=" + off(servers),
                TITLE_SETTING)) {
            all.addAll(List.of("-c", setting));
        }
        session.ifPresent(all::add);
        return List.copyOf(all);
    }

    /** The arguments that list the MCP servers the interface would start in {@code folder}. */
    static List<String> listing(Path folder) {
        List<String> all = new ArrayList<>(List.of("mcp", "list", "--json"));
        all.addAll(closed(folder));
        return List.copyOf(all);
    }

    private static List<String> closed(Path folder) {
        return List.of(
                "--disable",
                "multi_agent",
                "--disable",
                "multi_agent_v2",
                "--disable",
                "apps",
                "--disable",
                "hooks",
                "--disable",
                "plugins",
                "-c",
                "project_root_markers=[]",
                "-c",
                "projects={" + quoted(folder.toString()) + "={trust_level=\"untrusted\"}}");
    }

    /** Codex adds its own server only where no other has its name: one that is off keeps it away. */
    private static String off(List<String> servers) {
        List<String> each = new ArrayList<>();
        for (String server : new TreeSet<>(servers)) {
            each.add(quoted(server) + "={enabled=false}");
        }
        if (!servers.contains(OWN_SERVER)) {
            each.add(quoted(OWN_SERVER) + "={command=\"false\",enabled=false}");
        }
        return "{" + String.join(",", each) + "}";
    }

    /** The names in the answer to {@link #listing}. */
    static List<String> servers(String answer) throws IOException {
        JsonNode list;
        try {
            list = JSON.readTree(answer);
        } catch (JsonProcessingException notJson) {
            list = null;
        }
        if (list == null || !list.isArray()) {
            throw new IOException("Codex did not list its MCP servers");
        }
        List<String> names = new ArrayList<>();
        for (JsonNode server : list) {
            String name = server.path("name").asText("");
            if (name.isEmpty()) {
                throw new IOException("Codex listed an MCP server without a name");
            }
            names.add(name);
        }
        return names;
    }

    /** A string of TOML: what JSON escapes, TOML reads the same way. */
    private static String quoted(String text) {
        try {
            return JSON.writeValueAsString(text);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("A string is always JSON", impossible);
        }
    }

    /** The id of the thread a new interface shows in its title, once it is past its first screens. */
    static Optional<String> thread(String title) {
        Matcher shown = TITLE.matcher(title);
        if (!shown.find()) {
            return Optional.empty();
        }
        String id = shown.group(1);
        if (id.length() > CUT_ID) {
            return Optional.of(id);
        }
        // A thread without a name shows its whole id in place of it
        return Optional.ofNullable(shown.group(2))
                .filter(name -> THREAD.matcher(name).matches() && name.startsWith(id));
    }

    /** Whether the title shows {@code session}. */
    static boolean shows(String title, String session) {
        return shownId(title).filter(session::startsWith).isPresent();
    }

    /** Whether the title shows a thread that is not {@code session}: the user started or opened another in the tab. */
    static boolean showsAnother(String title, String session) {
        return shownId(title).filter(id -> !session.startsWith(id)).isPresent();
    }

    private static Optional<String> shownId(String title) {
        Matcher shown = TITLE.matcher(title);
        return shown.find() ? Optional.of(shown.group(1)) : Optional.empty();
    }

    /**
     * Whether {@code screen} only asks to open the folder without its settings, as the arguments say: Enter there saves
     * nothing. The other question of the same screen saves the folder as trusted, and is never answered.
     */
    static boolean asksToOpenRestricted(String screen) {
        return screen.contains("Folder access")
                && screen.contains("› 1. Open restricted")
                && !screen.contains("Trust and continue");
    }
}
