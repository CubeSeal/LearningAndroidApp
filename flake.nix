{
  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixpkgs-unstable";
    flake-utils.url = "github:numtide/flake-utils";
  };

  outputs = { self, nixpkgs, flake-utils }@inputs:
    flake-utils.lib.eachDefaultSystem (system:
      let
        pkgs = import nixpkgs {
          inherit system;
          config = {
            allowUnfree = true;
            android_sdk.accept_license = true;
          };
        };

        androidComposition = pkgs.androidenv.composeAndroidPackages {
          buildToolsVersions = [ "35.0.0" ];

          # You can use "36", but see note below.
          platformVersions = [ "35" "36" ];

          includeEmulator = true;
          includeSystemImages = true;

          # This is the Play Store / Pixel-like image.
          systemImageTypes = [ "google_apis_playstore" ];

          # For x86_64 Linux desktop emulator.
          abiVersions = [ "x86_64" ];

          extraLicenses = [
            "android-sdk-license"
            "android-sdk-preview-license"
            "android-sdk-arm-dbt-license"
            "intel-android-extra-license"
            "intel-android-sysimage-license"
          ];
        };

        androidSdk = androidComposition.androidsdk;

        # JDK 17 is AGP 8.10's baseline; used by the Gradle CLI (`./gradlew test`, etc.).
        jdk = pkgs.jdk17;
      in
      {
        devShells.default = pkgs.mkShell {
          buildInputs = [
            (pkgs.android-studio.withSdk androidSdk)
            androidSdk
            jdk
            pkgs.kotlin-language-server
            # Version control and the dev scripts in tools/dev/.
            pkgs.jujutsu
            pkgs.nushell
          ];

          ANDROID_HOME = "${androidSdk}/libexec/android-sdk";
          ANDROID_SDK_ROOT = "${androidSdk}/libexec/android-sdk";
          JAVA_HOME = "${jdk.home}";

          # The repo-scoped `jj push` alias (tools/dev/jj-push.nu). jj keeps repo config outside the
          # repo, so it can't be committed; the shell sets it each time it loads instead.
          shellHook = ''
            jj config set --repo aliases.push \
              '["util", "exec", "--", "nu", "'"$PWD"'/tools/dev/jj-push.nu"]' >/dev/null
          '';
        };
      }
    );
}
