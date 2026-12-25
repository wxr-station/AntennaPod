let
  pkgs = import <nixpkgs> {
    config = {
      allowUnfree = true;
      android_sdk.accept_license = true;
    };
  };
  buildToolsVersion = "36.0.0";

  androidSdk =
    (pkgs.androidenv.composeAndroidPackages {
      buildToolsVersions = [ buildToolsVersion ];
      platformVersions = [ "36" ];
      includeEmulator = false;
      includeSystemImages = false;
      includeNDK = false;
      includeCmake = false;
      includeSources = false;
    }).androidsdk;
  sdkRoot = "${androidSdk}/libexec/android-sdk";
in
pkgs.mkShell {
  packages = [
    androidSdk
    pkgs.jdk21
    pkgs.nodejs
  ];

  ANDROID_HOME = sdkRoot;
  JAVA_HOME = pkgs.jdk21.home;
  GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${sdkRoot}/build-tools/${buildToolsVersion}/aapt2";

  shellHook = ''
    export PATH="${sdkRoot}/build-tools/${buildToolsVersion}:$PATH"
  '';
}
