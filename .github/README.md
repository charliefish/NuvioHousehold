# Nuvio Household for Android TV

A modified edition of [Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One) for household use. This independent project keeps Nuvio’s player and layout, with a two-field sign-in, a simpler menu, sports priorities and separate Movies and Series tabs. It supplies no accounts, subscriptions or media.

## Installing and updating

Install the [latest signed universal APK](https://github.com/charliefish/NuvioHousehold/releases/latest/download/Household.apk) on your Android TV. This link follows the latest published Household release. [All versions and source files](https://github.com/charliefish/NuvioHousehold/releases) are also available. The original app and local debug builds have different package identities.

After signing in, choose **Update** on Home when a new release is available. Android may ask for installation permission or confirmation. **Later** defers the reminder until a fresh start or the next check after six hours. The app keeps playing when you leave Home.

## How releases work

The [upstream check](https://github.com/charliefish/NuvioHousehold/actions/workflows/household-sync.yml) compares published releases four times a day. Conflicts and failed tests stop promotion. [Signing and publishing](https://github.com/charliefish/NuvioHousehold/actions/workflows/household-release.yml) run separately with a dedicated certificate. A successful build alone does not establish device compatibility or service availability.

[Upstream version](../household/sync-release.json) · [Household defaults](../household/defaults.md) · [Build guide](../household/README.md) · [Update workflow](../household/sync.md) · [Upstream documentation and credits](../README.md) · [GPLv3](../LICENSE)

Household modifications dated 30 December 2026. Original attributions and third-party notices are retained. Use only with content you are authorised to access. Never put account details, playlist links or access tokens in public reports.
