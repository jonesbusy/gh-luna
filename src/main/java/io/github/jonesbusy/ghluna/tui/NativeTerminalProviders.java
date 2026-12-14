package io.github.jonesbusy.ghluna.tui;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * TamboUI finds its terminal backend and capabilities through ServiceLoader. The native image lists the service files
 * (application.properties) but must also know the provider classes for reflection, or the TUI fails to start.
 * Named as strings: the JLine backend is a runtime dependency, not on the compile classpath.
 */
@RegisterForReflection(
        classNames = {
            "dev.tamboui.backend.jline3.JLineBackendProvider",
            "dev.tamboui.capability.core.CoreCapabilityProvider"
        })
final class NativeTerminalProviders {

    private NativeTerminalProviders() {}
}
