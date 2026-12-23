package io.github.jonesbusy.ghluna.github;

/**
 * An alert GitHub numbers in its repository: Dependabot's, code scanning's and secret scanning's, which GitHub can also
 * dismiss or resolve, unlike a repository security advisory.
 */
public sealed interface NumberedAlert extends SecurityAlert
        permits DependabotAlert, CodeScanningAlert, SecretScanningAlert {

    /** The alert's number in its repository, as its address on GitHub ends. */
    int number();

    @Override
    default String id() {
        return String.valueOf(number());
    }

    @Override
    default String reference() {
        return "#" + number();
    }
}
