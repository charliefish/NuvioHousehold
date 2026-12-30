# Keeping Nuvio Household current

The two workflows sit idle in a local checkout. Source updates and TV releases have separate controls. Neither runs on the Mac. Hosted jobs may use the owner's GitHub Actions allowance.

## Source updates

Once installed in your own GitHub repository with Actions enabled, `.github/workflows/household-sync.yml` checks the [latest published Nuvio One release](https://github.com/zoga2o3-ops/Nuvio-One/releases/latest) at 00:37, 06:37, 12:37 and 18:37 UTC or on manual dispatch from the default branch. The baseline is recorded in [sync-release.json](sync-release.json). A tag containing “beta” can qualify if the publisher marks it as the latest regular release. Drafts and releases flagged as prereleases are excluded. The workflow never tracks the upstream development branch.

The verifier fetches the two tags, validates the older tag's commit against the pin and applies the changes between their trees with a three-way patch. Both upstream tags must still exist. The downstream project can have independent or shallow history. Downstream-only files stay intact. The patch excludes the following paths. Review changes there separately.

- `.github/`, `household/`, `keystore/`, `.gitmodules` the root `.gitattributes` and the unused `libmpv-android` submodule reference
- The `com/nuvio/tv/household` directories under `app/src/main/java` and `app/src/test/java`
- `app/src/main/res/values/household_strings.xml`

A read-only runner checks the sync fixtures, `household/check.py`, household unit tests and full debug assembly. It uses Java 17, Go 1.27.3, Android SDK 36, Build Tools 36.0.0, NDK 29.0.14206865 and CMake 3.22.1. A separate runner recomputes the tested Git tree from the original trusted revision without checking out or executing candidate code. Its write permission allows a single fast-forward to the downstream default branch. Branch protection can prevent that push. Keep protections in place and review failures.

Run `python3 -B household/test_sync.py -v` from the project root for offline tests with throwaway Git repositories. The other entry points in `sync.py` require disposable CI checkouts.

On conflicts, a moved base tag, a stale release date, a changed candidate or failed tests, inspect the Actions log. Resolve conflicts in a separate branch by comparing both upstream revisions. Advance the pin only with the corresponding tested source. To undo a promotion, pause the schedule and revert that commit to restore the previous source and pin.

## Optional signed releases

`.github/workflows/household-release.yml` is disabled by default. Keep it disabled until the project, third-party notices, source requirements, server and branding have been reviewed for publication. The release channel requires a **dedicated public GitHub repository** because the stock updater reads the public API anonymously. A public release exposes the code, server address and APK to everyone. For a private prototype leave this off. Start any public repository from a reviewed clean snapshot to avoid carrying old signing files in Git history. Do not put accounts, passwords, private endpoints or signing material in source control.

1. Configure a protected GitHub environment named `household-release`. Restrict it to the default branch, restrict signing to the protected release job and keep the signing material out of all build and test jobs. The automatic path can publish only a verified promotion from this repository. Adding a required reviewer will pause each automatic release for approval.
2. Use a unique Android distribution key with a secure backup. In that environment set secrets `HOUSEHOLD_KEYSTORE_BASE64`, `HOUSEHOLD_KEY_ALIAS`, `HOUSEHOLD_STORE_PASSWORD` and `HOUSEHOLD_KEY_PASSWORD`. Set the environment variable `HOUSEHOLD_CERT_SHA256` to the certificate's SHA-256 fingerprint, 64 lowercase hex characters with no separators.
3. Set repository variables `HOUSEHOLD_RELEASE_REPOSITORY` to the exact downstream `owner/repo` and `HOUSEHOLD_SERVER` to the approved HTTPS origin. An optional port is allowed. No path, query, account or fragment is allowed. The address is visible in the APK. Set `HOUSEHOLD_RELEASE_ENABLED` to `true` last.
4. For the first release, dispatch manually with the reviewed 40-character SHA of the current default branch. Later successful sync runs can queue builds only when the current commit has the expected parent, changed pin and matching run ID and attempt. A no-change check does not queue a release build.
5. The read-only builder tests and assembles unsigned Full Release APKs. A fresh protected runner archives the exact source, checks app identity and version, signs with the pinned key and verifies signatures. It never runs project build scripts. A draft contains the signed ARM64, ARMv7 and universal APKs, a byte-for-byte copy of the signed universal APK called `Household.apk` for Downloader, `source.zip`, `notices.zip` and the OpenVPN 2 corresponding source. Every asset digest must match before publishing. Investigate any leftover draft before a fresh run. The signer needs write access to this repository's releases.

Inspect the built app on a test TV and verify login, saved settings and playback with an authorised test account before recommending a rollout. The packaging steps alone cannot establish completeness of third-party source or licence obligations. Keep optional upstream publisher integrations out of the build unless separately configured and authorised.

## How a TV finds a newer build

The full release build points `-PlivetvUpdateRepo` at its own repository. The [updater](../app/src/full/java/com/nuvio/tv/updater/UpdateRepository.kt) reads GitHub's latest release for stable and sorts eligible versions for beta. It uses semantic versions, independent of publication dates. The workflow publishes `1.0.<run number>` with Android version code `1000000 + run number`. Keep this workflow's run counter increasing. To roll back a TV change, release the reverted code with a higher version.

[Asset selection](../app/src/full/java/com/nuvio/tv/updater/AbiSelector.kt) requires `NuvioOne-` filenames. GitHub must report the asset's SHA-256. The [APK verifier](../app/src/full/java/com/nuvio/tv/updater/UpdateApkVerifier.kt) checks `tv.nuvio.household`, version name, version code, signer and compatible ABI. The debug package and original upstream app are separate installations.

The household updater offers Update and Later on Home after sign-in. Later defers the prompt for six hours or until a cold start. A resumed Home checks when due, with a six-hour interval after success and a fifteen-minute retry after failure. The update button starts download, verification and the Android installer. Android may request installation permission or confirmation.
