# Nuvio One household test

This is a local modification of [Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One/releases/tag/1.2.0-beta.8.2) dated 29 December 2026. The current base is recorded in [sync-release.json](sync-release.json). Keep the [GPLv3 licence](../LICENSE), original attribution, notices and corresponding source with any build you share. Verify third-party licences, branding, service terms and territorial rights before distribution. The client supplies no channels or service.

The [current defaults](defaults.md) cover the household On Demand tabs, visible copies and provider title cleanup. The main catalogue, matching and player still use Nuvio's original source identifiers.

## First launch

Start with the exact household test build. The original Nuvio account question is replaced by a login with Username and Password. The app keeps the original Home, guide, player, media pages and device layout. The [chosen defaults](defaults.md) set the Home rows, sidebar order and guide behaviour. It uses the existing layout without a second setup wizard. The Settings cog, Curio, OneTube and Music are hidden from the main sidebar. Franchise Road Maps remains available on Home while the other rows await content. The empty Home fallback opens the original sidebar. Contextual player options and other original settings routes are still available. This is a convenience change, not a kiosk lock.

Use the following test cases in order on a clean emulator. These are synthetic inputs for the reserved demo origin. Never enter real service credentials into a test build.

| Username | Password | Expected result |
|---|---|---|
| demo | wrong | Sign-in error |
| expired | demo | Subscription expired and renewal guidance |
| short | demo | Original app opens, then returns to login after one minute |
| demo | demo | Original app opens and remembers this test login |

The demo signs in locally and creates no playlist. On Demand stays in the sidebar with the default switches enabled, even before any films or series arrive. Its empty page explains how to return to the menu. The full upstream client retains Android network permissions. Provider access, guide population, channel playback and sports matching require a separate authorised test. A new APK can be installed alongside the original using its separate application ID. The original launcher artwork and title are retained. The test ID is `tv.nuvio.household.debug`.

## Account checks

The server address belongs in the build. Only an HTTPS origin is accepted. A configured build checks the account, imports a managed Xtream source through Nuvio's repository and waits for channels before saving the login. Movies, series and the embedded guide use the original import logic. The app stores the managed playlist and credentials in Nuvio's existing storage. The new session marker keeps only an ID, deadline and login status. Review the original storage, logs, cloud sync and backup behaviour before entering real credentials. A preset address can be read from an APK and must never contain a secret.

The app checks on every foreground visit and every 15 minutes while in use, or sooner at the known expiry. On an outage, an existing foreground session retries in 60 seconds or at its earlier deadline. An unverified cold start stays on login. A missing date cannot erase a previous deadline. A confirmed renewal can extend it. A definitive expiry stops access to the navigation tree, removes household-managed playlist entries and explains the return to login. This client-side check does not replace server-side enforcement.

## Building locally

Use Java 17, Gradle 8.13, Android SDK 36 with Build Tools 35 and 36, NDK 29.0.14206865, CMake 3.22.1 and Go 1.27.3. See [the original build notes](../README.md#building) and the [household update workflow](sync.md). From a clean source checkout run the following.

```sh
touch local.properties local.dev.properties
python3 -B household/test_sync.py -v
python3 household/check.py
bash gradlew --no-daemon --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process \
  "-Dorg.gradle.jvmargs=-Xmx9g -XX:+UseG1GC -XX:ActiveProcessorCount=5 -Dfile.encoding=UTF-8" \
  :app:testFullDebugUnitTest --tests 'com.nuvio.tv.household.*' --tests 'com.nuvio.tv.updater.*' :app:assembleFullDebug
```

The debug build uses Android's local test key. The upstream public keystore is excluded. Without a configured release feed the original developer's APKs cannot replace this build. No hosted job, publishing or device installation is activated by these files. Hosted release builds need their own stable signing certificate, release repository and approved service origin. Missing original publisher integrations may affect account sync, metadata, trailers, external services and advanced codecs. The release workflow is disabled by default.
