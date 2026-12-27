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
