{
  description = "gh-luna: a read-only terminal UI for GitHub pull requests and issues";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-26.11";

  # Pinned to a GitHub release: version and the sha256 of each platform's archive (SHA256SUMS of the release).
  # Renovate updates both (see .github/renovate.json). Keep one line per platform.
  outputs = { nixpkgs, ... }:
    let
      version = "0.0.14";
      releases = {
        aarch64-darwin = { platform = "osx-aarch_64"; hash = "sha256:351edd88afe136447a7af4f73aa500c9a8c2faef23a0c97b33746f384c9f44c8"; };
        aarch64-linux = { platform = "linux-aarch_64"; hash = "sha256:dcc45f3c3f36b7df40ba48b00b4938a08cdc3e8fcc76c26b9f1baf42cd0b7c86"; };
        x86_64-linux = { platform = "linux-x86_64"; hash = "sha256:afcbd8b759fcdf49e808aaff1a4736f4e595da0c1b8f2386e3570acef5860545"; };
      };
      systems = builtins.attrNames releases;
      forAllSystems = nixpkgs.lib.genAttrs systems;
      package = system:
        let
          pkgs = import nixpkgs { inherit system; };
          release = releases.${system};
          # The hash is of the zip as published in SHA256SUMS
          src = pkgs.fetchurl {
            url = "https://github.com/jonesbusy/gh-luna/releases/download/${version}/gh-luna-${version}-${release.platform}.zip";
            hash = release.hash;
          };
        in
        pkgs.stdenvNoCC.mkDerivation {
          pname = "gh-luna";
          inherit version src;
          # The native executable is dynamically linked against the system glibc: patch its interpreter for Nix
          nativeBuildInputs = [ pkgs.unzip ] ++ pkgs.lib.optionals pkgs.stdenv.hostPlatform.isLinux [ pkgs.autoPatchelfHook ];
          buildInputs = pkgs.lib.optionals pkgs.stdenv.hostPlatform.isLinux [ pkgs.stdenv.cc.cc.lib pkgs.zlib ];
          dontBuild = true;
          installPhase = ''
            runHook preInstall
            install -Dm755 bin/gh-luna "$out/bin/gh-luna"
            install -Dm644 LICENSE "$out/share/licenses/gh-luna/LICENSE"
            runHook postInstall
          '';
          meta = {
            description = "A read-only terminal UI for GitHub pull requests and issues";
            homepage = "https://github.com/jonesbusy/gh-luna";
            license = pkgs.lib.licenses.mit;
            mainProgram = "gh-luna";
            platforms = systems;
          };
        };
    in
    {
      packages = forAllSystems (system: {
        default = package system;
        gh-luna = package system;
      });

      apps = forAllSystems (system: {
        default = {
          type = "app";
          program = "${package system}/bin/gh-luna";
        };
      });
    };
}
