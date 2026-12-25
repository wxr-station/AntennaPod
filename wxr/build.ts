#!/usr/bin/env node
import { spawnSync } from "node:child_process";
import { copyFileSync, mkdirSync, readFileSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join, resolve } from "node:path";

const SIGNING = process.env.ANTENNAPOD_WXR_SIGNING ?? join(homedir(), ".config/antennapod-wxr/keystore.properties");
const BUILT = "app/build/outputs/apk/play/release/app-play-release.apk";
const OUTPUT_DIR = "app/build/wxr";

const HELP = `Builds and signs the release APK of this fork, see wxr/README.md.

Usage: nix-shell wxr/shell.nix --run wxr/build.ts
The version is the one in app/build.gradle. The key is the one in ${SIGNING},
or in the file that ANTENNAPOD_WXR_SIGNING names. The APK ends up in ${OUTPUT_DIR}.`;

function run(command: string, args: string[], env = process.env) {
  const { status } = spawnSync(command, args, { stdio: "inherit", env });
  if (status !== 0) process.exit(status ?? 1);
}

if (process.argv.length > 2) {
  console.log(HELP);
  process.exit(process.argv[2] === "--help" ? 0 : 1);
}

const version = /versionName "(.+)"/.exec(readFileSync("app/build.gradle", "utf8"))?.[1];
if (!version || !/^\d+\.\d+\.\d+-wxr\.\d+$/.test(version)) {
  console.error(`The version in app/build.gradle must look like 3.13.0-wxr.1, not ${version}`);
  process.exit(1);
}

const signing = Object.fromEntries(
  readFileSync(SIGNING, "utf8")
    .split("\n")
    .filter((line) => line.includes("="))
    .map((line) => [line.slice(0, line.indexOf("=")), line.slice(line.indexOf("=") + 1)]),
);
run("./gradlew", ["--no-scan", "--console=plain", ":app:assemblePlayRelease"], {
  ...process.env,
  ORG_GRADLE_PROJECT_releaseStoreFile: resolve(dirname(SIGNING), signing.storeFile),
  ORG_GRADLE_PROJECT_releaseStorePassword: signing.storePassword,
  ORG_GRADLE_PROJECT_releaseKeyAlias: signing.keyAlias,
  ORG_GRADLE_PROJECT_releaseKeyPassword: signing.keyPassword,
});

mkdirSync(OUTPUT_DIR, { recursive: true });
const apk = join(OUTPUT_DIR, `antennapod-${version}.apk`);
copyFileSync(BUILT, apk);
run("apksigner", ["verify", "--print-certs", apk]);
console.log(apk);
