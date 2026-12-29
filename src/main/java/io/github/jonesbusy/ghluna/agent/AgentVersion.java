package io.github.jonesbusy.ghluna.agent;

import java.io.IOException;
import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Pattern;

record AgentVersion(int major, int minor, int patch) {
    private static final Pattern RELEASE =
            Pattern.compile("(?:^|\\s)v?(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})(?=\\+|\\.?(?:\\s|$))");
    private static final Comparator<AgentVersion> ORDER = Comparator.comparingInt(AgentVersion::major)
            .thenComparingInt(AgentVersion::minor)
            .thenComparingInt(AgentVersion::patch);

    private static AgentVersion minimum(AgentKind kind) {
        return switch (kind) {
            case CLAUDE -> new AgentVersion(2, 1, 358);
            case OPENCODE -> new AgentVersion(2, 6, 7);
            case PI -> new AgentVersion(1, 12, 0);
            case CODEX -> new AgentVersion(0, 180, 0);
            case COPILOT -> new AgentVersion(1, 0, 129);
            case HERMES -> new AgentVersion(1, 1, 2);
        };
    }

    private static Optional<AgentVersion> parse(String line) {
        var match = RELEASE.matcher(line);
        if (!match.find()) {
            return Optional.empty();
        }
        return Optional.of(new AgentVersion(
                Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)), Integer.parseInt(match.group(3))));
    }

    static void require(AgentKind kind, Optional<String> line) throws IOException {
        AgentVersion minimum = minimum(kind);
        Optional<AgentVersion> found = line.flatMap(AgentVersion::parse);
        if (found.isPresent() && ORDER.compare(found.get(), minimum) >= 0) {
            return;
        }
        String reason = found.map(version -> kind.title() + " " + version + " is too old")
                .orElse("Could not read " + kind.program() + " --version");
        throw new IOException(reason + ". Upgrade " + kind.program() + " to " + minimum + " or later and retry.");
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
