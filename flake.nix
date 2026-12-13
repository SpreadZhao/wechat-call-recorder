{
  description = "WeChat call recorder for Pixel";
  inputs.naw.url = "github:SpreadZhao/NAW";
  inputs.nixpkgs.follows = "naw/nixpkgs";
  outputs =
    { naw, nixpkgs, ... }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config = {
          allowUnfree = true;
          android_sdk.accept_license = true;
        };
      };
      composition = pkgs.androidenv.composeAndroidPackages {
        platformVersions = [ "37" ];
        buildToolsVersions = [ "37.0.0" ];
        toolsVersion = null;
        includeCmake = false;
        includeNDK = false;
        includeEmulator = false;
        includeSystemImages = false;
      };
      sdk = composition.androidsdk.override {
        pkgs = pkgs // {
          jdk17 = pkgs.jdk21;
        };
      };
    in
    naw.lib.mkWorkspace {
      systems = [ system ];
      packages = [
        pkgs.jdk21
        sdk
        pkgs.zip
        pkgs.unzip
        pkgs.git
        pkgs.ripgrep
      ];
      links."AGENTS.md" =
        builtins.toFile "AGENTS.md" "Build with scripts/build inside the NAW shell. Record only WeChat calls.";
      shellHook = ''
        export ANDROID_HOME="${sdk}/libexec/android-sdk"
        export JAVA_HOME="${pkgs.jdk21.home}"
      '';
    };
}
