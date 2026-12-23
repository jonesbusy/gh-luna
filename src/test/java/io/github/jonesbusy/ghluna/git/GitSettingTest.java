package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What git's configuration list becomes: which value wins, which setting leads, and no secret in any of them. */
class GitSettingTest {

    private static List<GitSetting> parse(String... triples) {
        return GitSetting.parse(List.of(triples), "main");
    }

    @Test
    void theLastValueWinsAndTheOnesBeforeAreOverridden() {
        List<GitSetting> settings = parse(
                "global",
                "file:/home/me/.gitconfig",
                "user.email\nme@home",
                "local",
                "file:.git/config",
                "user.email\nme@work");

        assertEquals(
                List.of(
                        new GitSetting("local", ".git/config", "user.email", Optional.of("me@work"), false),
                        new GitSetting("global", "/home/me/.gitconfig", "user.email", Optional.of("me@home"), true)),
                settings);
    }

    @Test
    void aKeyOfSeveralValuesOverridesNone() {
        List<GitSetting> settings = parse(
                "local",
                "file:.git/config",
                "remote.origin.fetch\n+refs/heads/*:refs/remotes/origin/*",
                "local",
                "file:.git/config",
                "remote.origin.fetch\n+refs/pull/*:refs/pull/*");

        assertTrue(settings.stream().noneMatch(GitSetting::overridden));
        assertTrue(settings.getFirst().value().orElseThrow().contains("heads"), "in the order git reads them");
    }

    @Test
    void theOptionGhLunaPassesIsLeftOutAndOverridesNothing() {
        List<GitSetting> settings = parse(
                "global",
                "file:/home/me/.gitconfig",
                "submodule.recurse\ntrue",
                "command",
                "command line:",
                "submodule.recurse\nfalse");

        assertEquals(
                List.of(new GitSetting(
                        "global", "/home/me/.gitconfig", "submodule.recurse", Optional.of("true"), false)),
                settings);
    }

    @Test
    void theSettingsLookedForFirstLeadThenTheOthersByName() {
        List<GitSetting> settings = parse(
                "local",
                "file:c",
                "core.bare\nfalse",
                "local",
                "file:c",
                "branch.main.remote\norigin",
                "local",
                "file:c",
                "alias.st\nstatus",
                "local",
                "file:c",
                "user.name\nMe",
                "local",
                "file:c",
                "branch.dev.remote\nfork");

        assertEquals(
                List.of("user.name", "branch.main.remote", "alias.st", "branch.dev.remote", "core.bare"),
                settings.stream().map(GitSetting::name).toList());
    }

    @Test
    void aNameWithoutAValueHasNone() {
        GitSetting setting = parse("local", "file:c", "core.bare").getFirst();

        assertEquals(Optional.empty(), setting.value());
        assertEquals("core.bare", setting.line());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http.extraheader\nAuthorization: Basic s3cret",
                "http.https://github.com/.extraheader\nAUTHORIZATION: basic s3cret",
                "http.https://github.com/.extraheader\nX-Custom: s3cret",
                "credential.helper\n!f() { echo password=s3cret; }; f",
                "credential.https://example.com.username\ns3cret",
                "remote.origin.url\nhttps://me:s3cret@github.com/o/r.git",
                "remote.origin.url\nhttps://s3cret@github.com/o/r.git",
                "remote.origin.pushurl\nhttps://me:a/s3cret@github.com/o/r.git",
                "remote.origin.pushurl\nhttps://me:a s3cret@github.com/o/r.git",
                "remote.origin.url\nhttps://example.com/r.git?access_token=s3cret&x=1",
                "url.https://me:s3cret@github.com/.insteadof\nhttps://github.com/",
                "url.https://github.com/.insteadof\nhttps://me:s3cret@github.com/",
                "http.proxy\nhttp://me:s3cret@proxy:8080",
                "http.proxy\nme:s3cret@proxy:8080",
                "sendemail.smtppass\ns3cret",
                "github.token\ns3cret",
                "hub.oauthtoken\ns3cret",
                "alias.api\n!curl -H 'Authorization: token s3cret' https://api.github.com",
                "alias.api\n!curl -H 'X: Bearer s3cret' https://api.github.com",
                "alias.api\n!GH_TOKEN=ghp_s3cret gh api user",
                "alias.api\n!GH_TOKEN=github_pat_s3cret gh api user"
            })
    void aSecretIsNeverInASetting(String setting) {
        GitSetting read = parse("local", "file:.git/config", setting).getFirst();

        assertFalse(read.toString().contains("s3cret"), read.toString());
        assertFalse(read.line().contains("s3cret"), read.line());
        assertTrue(read.line().contains(GitSetting.MASK), read.line());
    }

    @ParameterizedTest
    @CsvSource({
        "remote.origin.url,git@github.com:octocat/gh-luna.git",
        "remote.origin.url,https://github.com/octocat/gh-luna.git",
        "user.email,me@example.com",
        "user.signingkey,~/.ssh/id_ed25519.pub",
        "branch.fix-token.remote,origin",
        "http.sslcertpasswordprotected,true",
        "core.sshcommand,ssh -i ~/.ssh/work"
    })
    void whatIsNoSecretReadsAsItIs(String name, String value) {
        assertEquals(
                name + "=" + value,
                parse("local", "file:c", name + "\n" + value).getFirst().line());
    }

    @Test
    void aMaskedUrlStillSaysWhereItGoes() {
        assertEquals(
                "remote.origin.url=https://***@github.com/o/r.git",
                parse("local", "file:c", "remote.origin.url\nhttps://me:pw@github.com/o/r.git")
                        .getFirst()
                        .line());
    }
}
