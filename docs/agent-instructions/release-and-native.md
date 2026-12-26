# Native image and releases

## Native image constraints

- Native builds use Mandrel 25 (the same as the Quarkus builder image). Keep CI and `release.yml` on the same version.
- JLine's JNI and FFM terminals fail the native build. `application.properties` excludes them with `--exclude-config`
  and keeps the exec terminal (`stty`). Do not remove those lines to "simplify" the config.
- TamboUI reads key bindings and backends from resources. Any new resource or `META-INF/services` provider must be
  listed in `quarkus.native.resources.includes`. The app starts in the native image only with those entries.
- Quarkus turns on `AOTSingleCallsiteInline`, which compiles a method called from one place into its caller. Every popup
  of `AppView.screen` ended up in one method of over 1 MB, more than an arm64 branch can jump (`Immediate has to be
  21bit signed number`), and only the macOS build failed. `application.properties` turns it off: keep it off.
- Quarkus initializes application classes at build time. Never keep a `Random` or `SecureRandom` in a static field: the
  native build rejects it in the image heap (`Detected an instance of Random/SplittableRandom class`), and the JVM
  tests do not notice. Create it where it is used.
- On Windows, `native-image.cmd` passes arguments through a `cmd.exe` loop. Keep the `--exclude-config` regexes free of
  `|`, `()`, `*` and `?`, and use one `--exclude-config` per directory.
- `quarkus.ssl.native=true` stays on: no extension asks for SSL support any more, and without it the executable
  cannot reach `api.github.com`. The tests use no network, so the native CI job runs `whoami` with an invalid token:
  "GitHub rejected the token" proves the HTTPS call worked.
- Verify a native change with `./mvnw verify -Dnative`. The CI pseudo-terminal step catches a backend that fails to
  load, so look at that step's log too.

## Versioning and tags

- The version is `${revision}` in `pom.xml`. Release builds pass `-Drevision=X.Y.Z` from the tag.
- Tags are bare `X.Y.Z` with no `v` prefix and no pre-release suffix. `release.yml` rejects anything else.
- Never push a tag without asking. Pushing a tag publishes a release.

## Release pipeline

1. [Release Drafter](../../.github/release-drafter.yml) keeps a draft release for the next version on `main`.
2. Pushing the tag runs [`release.yml`](../../.github/workflows/release.yml): native builds for four targets, the
   runner JAR, a smoke test of each artifact, and `SHA256SUMS`.
3. The job attaches the assets to the Release Drafter draft (or creates the release) and publishes it.
4. JReleaser ([`jreleaser.yml`](../../jreleaser.yml)) writes `Formula/gh-luna.rb` to `jonesbusy/homebrew-tap` and
   `bucket/gh-luna.json` to `jonesbusy/scoop-bucket`. It needs the `HOMEBREW_TAP_TOKEN` and `SCOOP_BUCKET_TOKEN`
   secrets, which the job checks before it publishes anything.

Each archive holds `bin/gh-luna` (or `bin/gh-luna.exe`), `README.md` and `LICENSE`. Keep that layout, because
`jreleaser.yml`, the Scoop manifest ([`scoop/manifest.json.tpl`](../../scoop/manifest.json.tpl)) and the Nix flake
depend on it. Each native build also attaches the bare executable as
`gh-luna-<os>-<arch>` (`linux-amd64`, `linux-arm64`, `darwin-arm64`, `windows-amd64.exe`): `gh extension install`
looks for exactly those names, so do not rename them.

## Nix flake

- `flake.nix` pins a published release: the version, and the SHA-256 of each platform's zip from `SHA256SUMS`.
- Renovate updates the version and the hashes (see the custom managers in `renovate.json`). Do not edit them by hand.
- The flake builds the release archive, not the source. A source change does not reach `nix run` until a release.
