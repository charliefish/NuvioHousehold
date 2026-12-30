# Nuvio One · household settings

## Household navigation

**Home → Live TV → Sports → On Demand → Search → Library → OneTube**

Home opens first. On Demand stays visible while the catalogue is loading or empty. The menu hides Music, Curio and the main Settings cog. OneTube keeps its own controls and link to Nuvio settings. The previous default sidebar is migrated once. Personal menu choices are preserved. Nuvio can still show conditional entries such as Recordings. Its player controls and options inside a page remain available.

One press of OK on a live channel opens full screen. The guide shows programme times in 24-hour format and remembers the previous group. Automatic playback of the previous channel is off in both full screen and preview. Opening on Favourites is off. The build uses a preset server and two login fields.

The previous test app wrote a Sports-off setting during its first launch. A one-time migration replaces that exact preset. An explicit saved guide choice can take precedence over a fresh-install default. The login and existing playlists stay in place.

## Home

The default Modern layout uses Nuvio's original artwork, cards, focus, progress indicators and routes. The household defaults apply to new profiles and prior test profiles whose sole saved row was Franchise Road Maps. A customised or synchronised list with other rows stays in place. The source of this order is [HouseholdHome.kt](../app/src/main/java/com/nuvio/tv/household/HouseholdHome.kt).

| Position | Row | When visible |
|---|---|---|
| 1 | Live Sports Now | Games in Sports’ Live Now section. A fixture starting later cannot fill this row. |
| 2 | Today's Football | Today's football in the same sections and league order as Sports. A match also appears here while live. |
| 3 | Continue Watching | Saved progress or the next episode through Nuvio's own Continue Watching feature. |
| 4 | Recently Watched Channels | The current profile's recent channels. |
| 5 | Favourite Channels | The current profile's saved favourites. |
| 6 | Recently Added Movies | Available films sorted using the catalogue's added dates. |
| 7 | Recently Added Series | Available series sorted using the catalogue's added dates. |
| 8 | Franchise Road Maps | Nuvio's original Build tile and available maps, even before watching a film. |

Empty rows drop out. Focus a fixture or channel for Nuvio's own preview above the row. The same football game can appear in both sports rows and shares its card artwork. Nuvio's optional extra sources, pinned collections and separate add-on progress can create additional rows. The sports and channel filters respect the existing visibility rules. The player still checks the chosen source. A match with no channel can be opened for information.

## Sports

Select **Sports → All Events → Today** from the sidebar with one press on Sports. Choosing Sports again starts a fresh visit, even after browsing another date or narrowing the list. Back from a game keeps the day and filters. The header keeps All Events, Hide Scores and Multiview. My Sports, Tables and League Networks are removed from the header. Previously saved shortcuts return to All Events. Date buttons fit as complete labels. Use Left and Right on the remote to reach the other days. Sport and league filters remain available. No teams are followed automatically.

Live Now, This Week, Upcoming and Finished remain separate. Within each section the list puts Premier League first, then UEFA Champions League, other football, rugby union and league, darts, golf and UFC. Other events follow. The original order resolves ties within each group. UFC is part of Nuvio's Fighting filter. Only sports with listings on the selected day appear in the filter row. The viewer can still change dates, sports and leagues.

Today follows the device clock and time zone. A match still live after midnight can carry over. Automatic regions also show the UK catalogue's rugby, darts and golf competitions, including Premiership Rugby and the URC in Cyprus. Explicit region and league selections are respected. Fixture coverage depends on the existing data feeds and guide. A fixture card does not guarantee a playable channel.

## Discover

Open a title, then press Play or choose an episode. Only Discover uses this automatic match. A known catalogue ID or the same title and release year is required. Conflicting IDs, ambiguous titles, missing episodes and unavailable catalogues fall back to manual selection. An episode must match both season and episode number. Numbers inferred from list order stay manual. Previously marked broken links are skipped. Visible matches are ranked using the available quality information, with 4K ahead of Full HD and HD. Catalogue labels cannot guarantee actual playback resolution. Hold OK on Play to pick manually. Your provider and parental controls still apply. Home and On Demand keep their version picker.

## On Demand

Movies opens first. Movies and Series use the existing Tidy View and the native Search button. When only one type has content, it opens directly. Empty rows disappear. The household header hides the Tidy View switch and group management, including the Menu shortcut. Fix Poster remains available.

Each tab starts with Continue Watching when available, then Recently Added. In 4K appears when at least four distinct titles carry a supported quality label. Trending, Popular and Top Rated require matching data. New Releases or New Episodes follows only when the provider labels a matching category. A series modification date alone never establishes a new episode. Up to six additional shelves use the available genres and visible provider groups. The first page of each shelf leads with titles that have not already appeared among the leading posters above it. Shared titles can follow. Empty and repetitive shelves are skipped. The full grids retain their original ordering. The focused feature uses the available description and artwork. On a Modern layout it takes less space below the first row. No preview plays automatically.

Browse by Genre, Directors and Collections follow the title rows. Genres and Collections open a full grid on the current tab. Back restores the selected tile. Each tab keeps its own folder focus. Protected folders keep the existing PIN flow. The folders use available artwork from the catalogue. When a picture is missing or fails, a labelled illustration stays in place. Films and series with a missing or failed poster show a coloured title card in the Modern rows and poster grids. A successful image load replaces the card. Authorised provider groups remain browsable even without ranking data.

The label **Stone Pier – 4K** means that the catalogue tags a copy with 4K, UHD or 2160p. A series label describes the listed series copy. Individual episodes, playback quality and the TV output can vary. MULTI and similar standalone decorations are removed from display names. The original source names and identities remain available to matching and playback. Home and On Demand both pass the selected provider copy to Details for direct Play. Manual selection stays available. The app preserves foreign titles and existing profile restrictions.

Enhanced artwork, duplicate merging, group name cleanup and direct Play are defaults. Selecting Play on a matched title can open a single copy or offer a version picker. Hold Play for the original manual sources. On the provider-only route films offer their versions in the details panel and multi-version shows ask for a copy before opening episodes. Existing automatic source selection remains off by default. Continue Watching uses provider progress, plus unambiguous exact cached matches among recent canonical titles. A missing or ambiguous match can still appear in the original Home history.

New profiles get these defaults. Earlier test profiles with the old untouched VOD preset get the updated preset. An absent Tidy flag previously meant off, so it now starts on even if a previous build removed that flag. Explicit saved choices otherwise remain in place.

## Recommendations to discuss

| Area | Current fresh install | Suggested household default |
|---|---|---|
| Sports | Shown. Goal pop-ups on, score delay 30 seconds, automatic channel switching off | Keep live scores and goal pop-ups on, with the current 30-second delay. Each household can follow teams separately. |
| TV guide | Favourites and Recent are visible. No fixed time offset. | Check local kick-off times in the UK and Cyprus before adjusting a guide source. Avoid a fixed offset across all homes. |
| Refresh and connection | Playlist every 24 hours, guide every 12. Reconnect and automatic backup channel on | Keep refresh and reconnect as they are for the trial. Verify exact channel matches before relying on backup selection. A second working feed is a separate requirement. |

## Three checks before wider use

1. Select the same fixture in Sports and in the guide. Check the local time, the channel and whether alerts get ahead of the actual picture.
2. Open one film and one episode, play them, leave halfway through and resume after reopening. Try a second audio track and subtitles where available.
3. Interrupt the connection during a test stream. Record the recovery time and which channel actually comes back. Keep the player and buffer settings unchanged until this test gives a reason to adjust them.

## Source

[Household defaults](../app/src/main/java/com/nuvio/tv/household/HouseholdDefaults.kt) · [Menu and visibility](../app/src/main/java/com/nuvio/tv/MainActivity.kt) · [Guide and player defaults](../app/src/main/java/com/nuvio/tv/livetv/model/LiveTvModels.kt) · [Fresh installs](../app/src/main/java/com/nuvio/tv/livetv/data/LiveTvPreferences.kt) · [Sports order](../app/src/main/java/com/nuvio/tv/household/HouseholdSports.kt) · [Sports options](../app/src/main/java/com/nuvio/tv/livetv/sports/SportsModels.kt) · [Movie and series tabs](../app/src/main/java/com/nuvio/tv/livetv/ondemand/OnDemandHomeScreen.kt) · [Direct play](../app/src/main/java/com/nuvio/tv/livetv/ondemand/OnDemandPlay.kt) · [PIN checks](../app/src/main/java/com/nuvio/tv/livetv/parental/ParentalControls.kt)
