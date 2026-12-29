package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

@Singleton
public class ProfileClient {

    private final GitHubHttp http;

    @Inject
    public ProfileClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    ProfileClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    public record PackageOwner(String login, boolean organisation, boolean viewer) {
        String path() {
            return (organisation
                            ? "/orgs/" + GitHubHttp.segment(login)
                            : viewer ? "/user" : "/users/" + GitHubHttp.segment(login))
                    + "/packages";
        }
    }

    public record PackageEntry(String name, String type, String repository, String url) {}

    public record Version(String name, List<String> tags, String published) {}

    public List<PackageEntry> packages(PackageOwner owner) throws IOException {
        var entries = new ArrayList<PackageEntry>();
        for (String type : List.of("container", "maven", "npm", "nuget", "rubygems", "docker")) {
            for (var node : http.every(owner.path() + "?package_type=" + type, 100, 10)) {
                entries.add(new PackageEntry(
                        text(node, "name"), type, text(node.path("repository"), "full_name"), text(node, "html_url")));
            }
        }
        return List.copyOf(entries);
    }

    public List<Version> versions(PackageOwner owner, PackageEntry entry) throws IOException {
        var versions = new ArrayList<Version>();
        String path = owner.path() + "/" + GitHubHttp.segment(entry.type()) + "/" + GitHubHttp.segment(entry.name())
                + "/versions";
        for (var node : http.every(path, 100, 10)) {
            var tags = new ArrayList<String>();
            for (var tag : node.path("metadata").path("container").path("tags")) tags.add(tag.asText());
            versions.add(new Version(
                    text(node, "name"),
                    List.copyOf(tags),
                    text(node, "created_at").split("T", 2)[0]));
        }
        return List.copyOf(versions);
    }

    public record Pin(String name, String description, String language, int stars) {}

    public record Profile(
            String login,
            boolean organisation,
            String name,
            String bio,
            String location,
            String website,
            Integer repositories,
            List<Pin> pins,
            String pronouns,
            String company,
            String status,
            boolean busy,
            Integer followers,
            Integer following,
            String since,
            List<String> organisations,
            boolean verified) {}

    private static final String QUERY = """
query($login:String!) {
 repositoryOwner(login:$login) {
 __typename login
 repositories(first:1,ownerAffiliations:[OWNER],privacy:PUBLIC){totalCount}
 ... on User {
 name bio location websiteUrl pronouns company createdAt status {message indicatesLimitedAvailability}
 followers {totalCount} following {totalCount} organizations(first:100){nodes{login}}
 ...Pins
 }
 ... on Organization {name description location websiteUrl isVerified ...Pins}
 }
}
fragment Pins on ProfileOwner {
 pinnedItems(first:6,types:[REPOSITORY]) {nodes{... on Repository {
 nameWithOwner description primaryLanguage{name} stargazerCount
 }}}
}
""";

    public Optional<Profile> profile(String login) throws IOException {
        var reply = http.graphqlReply(QUERY, GitHubHttp.JSON.createObjectNode().put("login", login));
        var p = reply.path("data").path("repositoryOwner");
        if (!p.hasNonNull("login")) {
            for (var error : reply.path("errors")) {
                if (!text(error, "type").equals("NOT_FOUND")) throw new IOException("GitHub refused the profile");
            }
            if (p.isNull() || !reply.path("errors").isEmpty()) return Optional.empty();
            throw new IOException("GitHub sent no profile");
        }
        boolean org = text(p, "__typename").equals("Organization");
        var pins = new ArrayList<Pin>();
        for (var pin : p.path("pinnedItems").path("nodes")) {
            if (pin.hasNonNull("nameWithOwner"))
                pins.add(new Pin(
                        text(pin, "nameWithOwner"),
                        text(pin, "description"),
                        text(pin.path("primaryLanguage"), "name"),
                        pin.path("stargazerCount").asInt()));
        }
        var groups = new ArrayList<String>();
        for (var group : p.path("organizations").path("nodes"))
            if (group.hasNonNull("login")) groups.add(text(group, "login"));
        return Optional.of(new Profile(
                text(p, "login"),
                org,
                text(p, "name"),
                text(p, org ? "description" : "bio"),
                text(p, "location"),
                text(p, "websiteUrl"),
                count(p, "repositories"),
                List.copyOf(pins),
                text(p, "pronouns"),
                text(p, "company"),
                text(p.path("status"), "message"),
                p.path("status").path("indicatesLimitedAvailability").asBoolean(),
                count(p, "followers"),
                count(p, "following"),
                text(p, "createdAt").split("T")[0],
                List.copyOf(groups),
                p.path("isVerified").asBoolean()));
    }

    private static Integer count(JsonNode p, String key) {
        var n = p.path(key).path("totalCount");
        return n.isNumber() ? n.asInt() : null;
    }

    /** Pages of saved replies read at most, 100 on each. */
    static final int REPLY_PAGES = 5;

    private static final String REPLIES_QUERY = """
query($after:String) {
 viewer {savedReplies(first:100,after:$after) {
 pageInfo{hasNextPage endCursor} nodes{title body}
 }}
}
""";

    /**
     * Blocking. The signed-in user's saved replies, the last updated first, as GitHub orders them. A classic token needs
     * the {@code read:user} scope, which a {@code gh} login does not have by default: the refusal says how to add it.
     */
    public List<SavedReply> savedReplies() throws IOException {
        List<SavedReply> replies = new ArrayList<>();
        var variables = GitHubHttp.JSON.createObjectNode();
        for (int page = 0; page < REPLY_PAGES; page++) {
            var reply = http.graphqlReply(REPLIES_QUERY, variables);
            for (var error : reply.path("errors")) {
                if (text(error, "type").equals("INSUFFICIENT_SCOPES")) {
                    throw new IOException("the token needs the read:user scope. Run gh auth refresh -s read:user");
                }
            }
            GitHubHttp.refuseErrors(reply, "GitHub refused the saved replies");
            var found = reply.path("data").path("viewer").path("savedReplies");
            for (var node : found.path("nodes")) {
                replies.add(new SavedReply(text(node, "title"), text(node, "body")));
            }
            if (!found.path("pageInfo").path("hasNextPage").asBoolean()) {
                break;
            }
            variables.put("after", text(found.path("pageInfo"), "endCursor"));
        }
        return List.copyOf(replies);
    }

    public record Contributions(int total, List<Integer> weeks, boolean restricted) {}

    public Contributions contributions(String login) throws IOException {
        var collection = http.partialGraphql(
                        """
query($login:String!){user(login:$login){contributionsCollection{
hasAnyRestrictedContributions contributionCalendar{totalContributions weeks{contributionDays{contributionCount}}}
}}}
""", GitHubHttp.JSON.createObjectNode().put("login", login), "Cannot read contributions")
                .path("user")
                .path("contributionsCollection");
        var calendar = collection.path("contributionCalendar");
        if (!calendar.hasNonNull("totalContributions")) throw new IOException("No calendar");
        List<Integer> weeks = new ArrayList<>();
        for (var week : calendar.path("weeks")) {
            int total = 0;
            for (var day : week.path("contributionDays"))
                total += day.path("contributionCount").asInt();
            weeks.add(total);
        }
        return new Contributions(
                calendar.path("totalContributions").asInt(),
                List.copyOf(weeks),
                collection.path("hasAnyRestrictedContributions").asBoolean());
    }
}
