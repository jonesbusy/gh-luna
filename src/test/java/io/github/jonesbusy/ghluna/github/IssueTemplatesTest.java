package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Issue forms become the Markdown GitHub writes from them; Markdown templates keep their text. */
class IssueTemplatesTest {

    private static final String BUG_FORM = """
            name: '🐛 Bug report'
            description: Create a bug report to help us improve
            title: '[Bug]: '
            labels: [bug, triage]
            type: Bug
            body:
              - type: markdown
                attributes:
                  value: |
                    **Never report security issues on GitHub**
              - type: input
                attributes:
                  label: Version
                  description: The version you use
                validations:
                  required: true
              - type: textarea
                attributes:
                  label: Reproduction steps
                  placeholder: run it with --debug
                  render: shell
              - type: dropdown
                attributes:
                  label: Operating system
                  options: [Linux, macOS, Windows]
                  default: 0
              - type: checkboxes
                attributes:
                  label: Checks
                  options:
                    - label: I searched the existing issues
                    - label: I read the documentation
            """;

    @Test
    void anIssueFormBecomesTheMarkdownGitHubWritesFromIt() {
        IssueTemplate template = IssueTemplates.parse("1-bug.yml", BUG_FORM).orElseThrow();
        assertEquals("🐛 Bug report", template.name());
        assertEquals("Create a bug report to help us improve", template.about());
        assertEquals("[Bug]:", template.title());
        assertEquals(List.of("bug", "triage"), template.labels());
        assertEquals(Optional.of("Bug"), template.type());
        assertEquals("""
                <!-- **Never report security issues on GitHub** -->

                ### Version

                <!--
                The version you use
                Required
                -->


                ### Reproduction steps

                <!-- Example: run it with --debug -->
                ```shell

                ```

                ### Operating system

                <!-- One of: Linux, macOS, Windows -->
                Linux

                ### Checks

                - [ ] I searched the existing issues
                - [ ] I read the documentation
                """, template.body());
    }

    @Test
    void aMarkdownTemplateKeepsItsTextAfterTheFrontMatter() {
        String text = """
                ---
                name: Feature request
                about: Suggest an idea
                title: "[Feature] "
                labels: enhancement, ui
                assignees: octocat
                ---

                **Is your feature request related to a problem?**
                """;
        IssueTemplate template = IssueTemplates.parse("feature.md", text).orElseThrow();
        assertEquals("Feature request", template.name());
        assertEquals("Suggest an idea", template.about());
        assertEquals("[Feature]", template.title());
        assertEquals(List.of("enhancement", "ui"), template.labels());
        assertEquals(List.of("octocat"), template.assignees());
        assertEquals("\n**Is your feature request related to a problem?**\n", template.body());
    }

    @Test
    void aMarkdownTemplateWithoutFrontMatterIsNamedAfterItsFile() {
        IssueTemplate template =
                IssueTemplates.parse("question.md", "Ask away\n").orElseThrow();
        assertEquals("question", template.name());
        assertEquals("Ask away\n", template.body());
    }

    @Test
    void anInvalidFormIsLeftOut() {
        assertTrue(IssueTemplates.parse("broken.yml", "name: [unclosed").isEmpty());
        assertTrue(IssueTemplates.parse("nameless.yml", "body: []").isEmpty());
        assertTrue(IssueTemplates.parse("bodiless.yml", "name: Bug").isEmpty());
    }

    @Test
    void theConfigTurnsOffBlankIssuesAndListsTheContactLinks() {
        IssueTemplate bug = IssueTemplates.parse("bug.yml", BUG_FORM).orElseThrow();
        IssueTemplates templates = IssueTemplates.of(List.of(bug), Optional.of("""
                        blank_issues_enabled: false
                        contact_links:
                          - name: Ask a question
                            url: https://community.example.org
                            about: Questions go to the forum
                          - name: Not a link
                            url: javascript:alert(1)
                        """), "octocat/gh-luna");
        assertFalse(templates.blankIssues());
        assertEquals(List.of(bug), templates.choices());
        assertEquals(
                List.of(new IssueTemplates.Link(
                        "Ask a question", "https://community.example.org", "Questions go to the forum")),
                templates.links());
    }

    @Test
    void templatesAreOrderedByFileNameAndEndWithTheBlankIssue() {
        IssueTemplate second = IssueTemplates.parse("2-feature.md", "b").orElseThrow();
        IssueTemplate first = IssueTemplates.parse("1-bug.md", "a").orElseThrow();
        IssueTemplates templates = IssueTemplates.of(List.of(second, first), Optional.empty(), "octocat/gh-luna");
        assertEquals(List.of(first, second, IssueTemplate.blank()), templates.choices());
    }

    @Test
    void withoutTemplatesTheBlankIssueIsOfferedEvenWhenTurnedOff() {
        IssueTemplates templates =
                IssueTemplates.of(List.of(), Optional.of("blank_issues_enabled: false"), "octocat/gh-luna");
        assertEquals(List.of(IssueTemplate.blank()), templates.choices());
    }

    @Test
    void onlyTemplateFilesAreRead() {
        assertTrue(IssueTemplates.templateFile("bug.yml"));
        assertTrue(IssueTemplates.templateFile("Feature.MD"));
        assertFalse(IssueTemplates.templateFile("config.yml"));
        assertFalse(IssueTemplates.templateFile("README.txt"));
    }
}
