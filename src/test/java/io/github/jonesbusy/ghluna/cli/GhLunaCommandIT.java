package io.github.jonesbusy.ghluna.cli;

import io.quarkus.test.junit.main.QuarkusMainIntegrationTest;

/** Same checks as {@link GhLunaCommandTest}, against the runner JAR, or the native executable with -Dnative. */
@QuarkusMainIntegrationTest
class GhLunaCommandIT extends GhLunaCommandTest {}
