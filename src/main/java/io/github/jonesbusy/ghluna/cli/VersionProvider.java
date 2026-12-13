package io.github.jonesbusy.ghluna.cli;

import org.eclipse.microprofile.config.ConfigProvider;
import picocli.CommandLine;

/** {@code --version} output, from the Maven project version. */
public class VersionProvider implements CommandLine.IVersionProvider {

    public static String version() {
        return ConfigProvider.getConfig()
                .getOptionalValue("quarkus.application.version", String.class)
                .orElse("unknown");
    }

    @Override
    public String[] getVersion() {
        return new String[] {"gh-luna " + version()};
    }
}
