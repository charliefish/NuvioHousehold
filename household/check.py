"""Stop a source update if it disconnected the household flow. No network or local credentials."""
from pathlib import Path
import json
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app'
MAIN = APP / 'src/main'
JAVA = MAIN / 'java/com/nuvio/tv'
CUSTOM = JAVA / 'household'
count = 0


def require(condition, reason):
    global count
    if not condition:
        sys.exit('Review required — ' + reason)
    count += 1


def source(path, *tokens):
    text = path.read_text()
    for token in tokens:
        require(token in text, f'{path.relative_to(ROOT)} missing {token}')
    return text


def main():
    pin = json.loads((ROOT / 'household/sync-release.json').read_text())
    require(re.fullmatch('[a-f0-9]{40}', pin['commit']), 'Check upstream pin')
    require((ROOT / 'LICENSE').is_file(), 'Keep upstream licence')
    require(not (ROOT / 'keystore/livetv-fork.jks').exists(), 'Remove public signing key')
    build = source(APP / 'build.gradle.kts', 'applicationId = "tv.nuvio.household"',
                   '"tv.nuvio.household.debug"', '?: "https://demo.invalid"',
                   'buildConfigField("String", "HOUSEHOLD_SERVER", buildConfigString(householdServer))',
                   'val updateRepo = householdRepo', 'householdRepo.isNotEmpty().toString()',
                   'if (householdUnsigned) null', 'signingConfig = signingConfigs.getByName("debug")')
    require('?: "zoga2o3-ops/Nuvio-One"' not in build, 'Original APK feed enabled')
    for name in ['UpdateRepository', 'WhatsNewViewModel']:
        source(APP / f'src/full/java/com/nuvio/tv/updater/{name}.kt', '!BuildConfig.FEATURE_IN_APP_UPDATES_ENABLED')
    main = source(JAVA / 'MainActivity.kt', 'HouseholdSignIn(', 'household.watch()',
                  'repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED)',
                  'onSubmit = household::signIn', 'HouseholdDefaults.showCurio && id !in hiddenPages',
                  'if (HouseholdDefaults.showSettingsCog) add(', 'if (isEmpty()) add(DrawerItem(Screen.Home.route',
                  'pages.order(sideMenuOrder)', 'openOnRoute ?: Screen.Home.route', 'pages.SPORTS ->',
                  'pages.ON_DEMAND ->', 'pages.LIVE_TV ->', 'pages.YOUTUBE ->', 'pages.MUSIC ->')
    updater = APP / 'src/full/java/com/nuvio/tv/updater'
    source(updater / 'UpdateViewModel.kt', 'reminder.due(', 'reminder.later(',
           'downloadStore.downloadedFileFor(update)', 'UpdateApkVerifier.verify(context, apk)',
           'installUpdateOrRequestPermission()', 'ApkInstaller.canRequestPackageInstalls(context)')
    source(updater / 'ui/UpdateBanner.kt', 'R.string.household_update', 'R.string.update_later',
           'onDownload()', 'onInstall()')
    source(updater / 'UpdateApkVerifier.kt', 'archive.packageName != context.packageName',
           'longVersionCode(archive) <= longVersionCode(installed)', 'sameSigner(installed, archive)')
    source(updater / 'UpdateRepository.kt', 'Checksum.fromDigest(asset.digest)')
    require('showBanner = updateState.showBanner && onUpdateHome' in main
            and 'updateViewModel.checkForUpdates(force = false' in main, 'Home update reminder disconnected')
    require('AuthQrSignInScreen(' not in main, 'Nuvio first-run login returned')
    require('HouseholdDemo(' not in main, 'Keep the stock Nuvio navigation tree')
    require('val onDemandInSidebar = liveTvSettingsNow.onDemandEnabled && liveTvSettingsNow.onDemandInSidebar' in main
            and 'onDemandHasContent' not in main and 'onDemandRepository.start()' in main,
            'Keep On Demand visible during catalogue import and start the repository')
    require('pages.ON_DEMAND -> if (onDemandInSidebar) DrawerItem(route = Screen.OnDemand.route' in main,
            'Keep the original On Demand destination')
    source(CUSTOM / 'HouseholdDefaults.kt', 'openOn = "HOME"', 'sportsInSidebar = true',
           'sideMenuOrder = "home,livetv,sports,ondemand,recordings,search,library,youtube,discover,calendar,curio,music"',
           'sideMenuHidden = "music"', 'showProgramTimes = true', 'use24HourClock = true',
           'openFullscreenOnSelect = true', 'rememberLastGroup = true', 'autoPlayLastChannel = false',
           'resumeLastInPreview = false')
    source(JAVA / 'livetv/data/LiveTvPreferences.kt', 'val d = HouseholdDefaults.liveTv',
           'SportsSettings(showInSidebar = HouseholdDefaults.sportsInSidebar)',
           'p[Keys.householdMenuV1] = true', 'p[Keys.householdMenuV2] = true')
    require('HouseholdSports.DRAWER_VISIT' in main and main.count('startSportsVisit()') == 3,
            'Reset Sports on menu selection and reselection')
    source(JAVA / 'ui/navigation/NuvioNavHost.kt', 'HouseholdSports.DRAWER_VISIT',
           'if (sportsShown) androidx.compose.runtime.key(visit)')
    home = JAVA / 'livetv/home'
    view = JAVA / 'ui/screens/home'
    source(home / 'HomeRows.kt', 'HouseholdHome.forProfile(HomeLiveRow.decode(json))',
           'HouseholdHome.managedOrder(order, saved)', 'HomeLiveRow.KIND_FRANCHISES')
    source(home / 'HomeLiveRowsViewModel.kt', 'SportsPageQuery(0, CHIP_ALL, null, null)',
           'HouseholdHome.today(page.sections)', 'homeRows.setEmptyLiveRows(it)')
    source(home / 'HomeLiveRowSection.kt', 'HouseholdHome.cards(scheduled, all)',
           'game.channels.isEmpty()', 'com.nuvio.tv.franchise.FranchiseHomeRow(',
           'LiveHeroArt.game(', 'LiveHeroArt.channel(', 'score = score)', 'if (!hideScores && ev.hasScore)')
    source(home / 'LauncherImages.kt', 'synchronized(cardLocks[', 'File.createTempFile(', 'tmp.renameTo(file)')
    source(view / 'ModernHomeContent.kt', 'LocalHomeLiveHero provides liveHero',
           'LiveHeroTitle(live, modifier = heroMetadataModifier)', 'FranchiseHomeFocus.hero.collectAsState()')
    source(home / 'HomeVodRowsHost.kt', 'vod.loadHomeScreenRows(specs)', 'vod.homeScreenRows.collect')
    source(view / 'HomeScreen.kt', 'val hasNativeRows = uiState.homeRows.any', 'hasNativeRows || uiState.catalogRows.isNotEmpty()')
    source(view / 'HomeViewModelCatalogPipeline.kt', 'homeLiveRows.emptyRowIds', 'liveVodCatalogs[key]?.takeIf { it.items.isNotEmpty() }')
    source(view / 'ModernHomePresentation.kt', 'sortBy { HouseholdHome.topRank(it.key) }', 'key = MODERN_ON_DEMAND_ROW_KEY')
    source(JAVA / 'franchise/FranchiseHomeRow.kt', 'FranchiseHomeFocus.BUILD', 'actions.openRoadBuilder')
    sport = JAVA / 'livetv/sports'
    screen = source(sport / 'SportsScreen.kt', 'var day by rememberSaveable { mutableIntStateOf(0) }',
                    'var chip by rememberSaveable { mutableStateOf<String?>(CHIP_ALL) }',
                    'if (SportsLaunch.takeOpenPicker()) picker = true', 'item(key = CHIP_ALL)',
                    'val rowsSport = followedSports.getOrNull(sportIndex)',
                    'val effectiveChip = rowsSport?.let { CHIP_SPORT + it.name } ?: CHIP_ALL',
                    'val topBarIndex = if (rowsSport == null) 0 else sportIndex + 2',
                    'badge = sections.liveCount', 'Modifier.focusRequester(firstChip).then(on(CHIP_ALL))',
                    'SportsScoresToggle(settings.hideScores', 'uiText("Multiview")',
                    'HouseholdSports.dayWindow(', 'dayTabReq(day)', 'onClick = { onDay(offset) }')
    require(all(t not in screen for t in ('viewModel.isFirstVisit()', 'item(key = CHIP_MINE)',
            'CHIP_TABLES', 'CHIP_NETWORKS', 'under League Networks')),
            'Keep Today in All Events first and remove the three extra Sports tabs')
    source(sport / 'SportsCatalog.kt', 'HouseholdSports.priority(it)', 'HouseholdSports.includeByDefault(league)',
           'val inRegion = defaultLeague(league, s)', 'val inRegion = defaultLeague(l, s)')
    lists = source(sport / 'SportsPageLists.kt',
                   'if (q.chip == CHIP_ALL && leagueView == null) HouseholdSports.orderSection(this)')
    require(lists.count('.forPageOrder()') == 5, 'Check all four Sports sections')
    vod = JAVA / 'livetv/ondemand'
    demand = source(vod / 'OnDemandHomeScreen.kt', 'viewModel.status.collectAsStateWithLifecycle()',
           'status.loading -> R.string.household_vod_loading', 'R.string.household_vod_empty',
           'R.string.household_vod_error', 'R.string.household_vod_back',
           'if (hasMovies && hasSeries)', 'HouseholdBrowse.shelves(state, shownKind, wantedType)', 'HouseholdBrowse.illustrated(',
           'focusedPosterBackdropTrailerEnabled = false', 'householdBrowse = true',
           'HouseholdDemand.collection(shownKind)', 'it.type == wantedType',
           'viewModel.isTidyFolderLocked(id)', 'id != TidyIds.ADULT_FOLDER',
           'firstOrNull { it in tabIds }?.let { openSeeAll(it) }',
           'viewModel.continueTarget(metaId)', 'TopButton(Icons.Default.Search')
    require(all(t not in demand for t in ('TidySwitch(', 'ManageVodGroupsPanel(', 'Icons.Default.Tune')),
            'Keep the household tabs free of catalogue settings')
    source(vod / 'OnDemandViewModel.kt', 'HouseholdDemand.RESUME', 'HouseholdDemand.RECENT',
           'HouseholdDemand.NEW', 'repository.withQualityHints(', 'VodHomeIds.continueMetaId(item.uid)',
           'TidyFilter(onlyGroups =', 'user.hidesVodCategory', 'ParentalControls.isLocked')
    nav = source(JAVA / 'ui/navigation/NuvioNavHost.kt', 'HomeVodRowsHost(',
                 'savedState.get<String>(com.nuvio.tv.livetv.ondemand.OnDemandPlay.KEY)')
    source(JAVA / 'ui/screens/search/DiscoverScreen.kt',
           'onNavigateToDetail(itemId, itemType, addonBaseUrl, card?.releaseInfo)')
    discover = nav.split('rootComposable(Screen.Discover.route', 1)[-1].split('rootComposable(Screen.Library.route)', 1)[0]
    require('HouseholdDiscover.YEAR_KEY, release.orEmpty()' in discover and nav.count('HouseholdDiscover.YEAR_KEY,') == 1,
            'Keep automatic matching scoped to details opened from Discover')
    require('HouseholdDiscover.find(' in nav and 'if (resolved == null) openStreams()' in nav and
            'discoverLookup?.cancel()' in nav.split('onPlayManuallyClick =', 1)[-1],
            'Preserve manual selection and the no-match fallback')
    source(vod / 'HouseholdDiscover.kt', 'year == item.year', 'wanted == known',
           'matches.mapNotNull(::id).distinct().size > 1', 'season == source.season && episode == source.episode',
           'onDemandPlayDirect', 'discover = true', '!BadStreamLinks.isBad(OnDemandStreams.providerStream(it))')
    source(JAVA / 'ui/screens/detail/MetaDetailsScreen.kt', 'showManualPlayOption = discoverDirectPlay || effectiveAutoplayEnabled')
    require('manualSelection = discoverRelease != null' in nav and 'selected.headers.takeIf' in nav,
            'No implicit replay of uncertain Discover results and retain provider request headers')
    source(vod / 'OnDemandRepository.kt', 'HouseholdDiscover.exact(allowed.filter', 'HouseholdDiscover.sameEpisode(', '(!discover || it.explicitNumbering)',
           'if (!discover && allowed.isEmpty()', 'profile.hidesVodCategory', 'user.hidesVodCategory',
           'ParentalControls.isLocked', 'it.enabled && it.importVod && it.hasVod')
    home_detail = nav.split('HomeVodRowsHost(', 1)[1].split('onPlay =', 1)[0]
    route = ['addonBaseUrl, onDemandUid ->', 'navController.navigate(', 'Screen.Detail.createRoute(',
             'navController.currentBackStackEntry?.savedStateHandle?.set(', 'OnDemandPlay.KEY, onDemandUid']
    require(all(t in home_detail for t in route) and
            [home_detail.index(t) for t in route] == sorted(home_detail.index(t) for t in route),
            'Home must pass the selected provider id to its new Details entry')
    require(nav.count('OnDemandPlay.KEY, onDemandUid') >= 3, 'Check provider playback from every entry point')
    source(vod / 'OnDemandHomeScreen.kt', 'androidx.compose.runtime.key(shownKind)',
           'if (activeBrowseKind.value != shownKind) return@saveFocus')
    source(JAVA / 'ui/screens/home/ModernHomeRows.kt', 'focusedFolder.intValue = index',
           'rowListState.scrollToItem(target)', 'rowListState.scrollBy(delta.toFloat())',
           'browseFolders && index == shownItems.lastIndex', 'end = FocusRequester.Cancel')
    source(vod / 'HouseholdBrowse.kt', 'HouseholdDemand.isRoot(it.catalogId)', 'HouseholdDemand.genreOrder(kind)',
           'HouseholdDemand.MIN_UHD', 'folder.textCardLocked', 'TidyIds.ADULT_FOLDER', 'it.type == type')
    source(vod / 'OnDemandViewModel.kt', 'tidyExclude + tidyAdult', 'TidyFilter(onlyUhd = true)', 'visibleGroupCovers(ordinary)')
    source(vod / 'OnDemandHome.kt', 'HouseholdVodTitle.label(', 'item.has4kCopy')
    source(vod / 'OnDemandViewModel.kt', 'HouseholdBrowse.needsFallback(rows, it)')
    source(JAVA / 'ui/screens/home/ModernHomeContent.kt', 'HouseholdFeature(', '!heroSceneStateLambda().heroBackdrop.isNullOrBlank()')
    source(JAVA / 'ui/screens/home/HouseholdFolderTile.kt', 'folderArtwork(', 'folder.textCardLocked')
    for card in ('ui/components/GridContentCard.kt', 'ui/screens/home/ModernHomeRows.kt'):
        source(JAVA / card, 'VodHomeIds.isOnDemandContentId(', 'if (vodPoster) failedVodCover = true',
               'failedVodCover = false', 'if (missingVodPoster)', 'HouseholdPosterFallback(')
    source(JAVA / 'ui/components/HouseholdPosterFallback.kt', 'text = title', 'drawWithCache')
    source(vod / 'OnDemandProviderDialog.kt', 'OnDemandVersionPicker(', 'viewModel.movieUrl(v.item)',
           'item.displayLabel()')
    source(vod / 'OnDemandRepository.kt', 'HouseholdVodTitle.is4k(name)', 'profile.hidesVodCategory(group)')
    source(vod / 'HouseholdVodTitle.kt', 'MULTI', '2160P', 'UHD', '– 4K')
    source(JAVA / 'livetv/data/LiveTvPreferences.kt', 'HouseholdDefaults.tidyOnDemand(', 'oldOnDemandPreset(')
    source(JAVA / "ui/screens/home/HomeScreen.kt",
           "if (showSettings) onOpenSettings else com.nuvio.tv.LocalOpenSidebar.current",
           'uiText("Open the Nuvio menu")')
    login = source(CUSTOM / 'HouseholdSignIn.kt', 'BrandWordmark(', 'R.string.servers_username',
                   'R.string.servers_password', 'isPassword = true', 'onSubmit(username, password)')
    require(login.count('InputField(') == 2, 'The login must only ask for username and password')
    require('rememberSaveable' not in login, 'Do not save entered passwords in instance state')
    vm = source(CUSTOM / 'HouseholdViewModel.kt','HouseholdPolicy.origin(BuildConfig.HOUSEHOLD_SERVER)',
                'followRedirects(false)', 'followSslRedirects(false)', 'HouseholdPolicy.status(',
                'HouseholdPolicy.refresh(', 'result.nextCheck(now())', 'HouseholdPolicy.EXPIRED',
                'repository.addXtream(', 'it.sourceId == id', 'vod.get().refreshSoon()', 'forgetHouseholdSource(')
    require('Log.' not in vm and 'println(' not in vm, 'Check login logging')
    source(JAVA / 'livetv/data/LiveTvRepository.kt', 'pl.xtreamEpgUrl()')
    manifest = ET.parse(MAIN / 'AndroidManifest.xml').find('application')
    android = '{http://schemas.android.com/apk/res/android}'
    require(manifest.get(android + 'allowBackup') == 'false', 'App backup became enabled')
    require(manifest.get(android + 'label') == '@string/app_name', 'Check original app label')
    print(f'PASS — {count} source and configuration checks against {pin["tag"]}')


if __name__ == '__main__':
    main()
