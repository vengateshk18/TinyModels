# Adding ads to TinyModels — where, which unit, how

> **Placement revision:** The current implementation temporarily disables the chat banner, puts the downloaded-model ad below all action buttons, and puts two native slots each on Paper Detail and Blog Detail (not the article or PDF reader). See [the implementation report](ADS_IMPLEMENTATION_REPORT.md). The notes below describe the original plan.

This is a working guide for wiring the AdMob units into the app. It builds on what is
**already in the repo** (consent flow, AdMob app ID, one paper banner) and covers every
placement, the exact file to touch, and the rules that keep each one safe.

> Ad unit IDs are not secrets (they ship inside the APK). Do **not** put an AdMob login,
> API key or `release.properties` content in this file or in git.

---

## 1. What already exists

| Piece | Where | Notes |
|---|---|---|
| AdMob SDK + consent library | `gradle/libs.versions.toml`, `app/build.gradle.kts` | `play-services-ads` 25.5.0, UMP 4.0.0 |
| AdMob **app** ID (release) | `app/src/main/AndroidManifest.xml` | `ca-app-pub-1239652378853704~9226271137` |
| Google **sample** app ID (debug) | `app/src/debug/AndroidManifest.xml` | Debug builds never touch the live consent setup |
| Consent (UMP) gate | `core/ads/AdConsent.kt`, `AdConsentGate.kt` | `rememberAdConsent(eligible)` returns true only when ads may be requested |
| Settings → "Ad privacy options" | `SettingsScreen.kt`, `rememberAdPrivacyOptions` | Required by UMP when the region needs it |
| One inline banner on paper detail | `core/ads/InlinePaperBanner.kt`, called from `DiscoverScreen.kt` (under the abstract) | Uses `BuildConfig.PAPER_DETAIL_AD_UNIT_ID` |
| Config test | `core/ads/PaperBannerConfigurationTest.kt` | Pins the app IDs and the debug test unit |

Two things in that list need a decision before more ads are added — see **§3**.

---

## 2. The ad units (from AdMob)

Publisher: `pub-1239652378853704`. AdMob app: `9226271137`.

| Ad unit name | Format | Ad unit ID | Screen |
|---|---|---|---|
| `collection_detail_native` | Native advanced | `ca-app-pub-1239652378853704/1473191626` | Collection detail |
| `model_detail_native` | Native advanced | `ca-app-pub-1239652378853704/2344641350` | Model detail |
| `downloaded_model_native` | Native advanced | `ca-app-pub-1239652378853704/8718478017` | Downloaded model detail |
| `game_setup_native` | Native advanced | `ca-app-pub-1239652378853704/2347289592` | Every game's setup screen |
| `Discover_Paper_Detail_Banner_1` | Native advanced | `ca-app-pub-1239652378853704/3713563347` | Paper detail, ad 1 |
| `Discover_Paper_Detail_Banner_2` | Native advanced | `ca-app-pub-1239652378853704/1570936537` | Paper detail, ad 2 |
| `blog_native_1` | Native advanced | `ca-app-pub-1239652378853704/1769926283` | Blog article reader, ad 1 |
| `blog_native_2` | Native advanced | `ca-app-pub-1239652378853704/4835073328` | Blog article reader, ad 2 |
| `chat_banner` | Banner | `ca-app-pub-1239652378853704/6631691521` | Chat room |
| `game_end_interstitial` | Interstitial | `ca-app-pub-1239652378853704/9895828317` | After a game, on "Play again" |
| `game_hint_rewarded` | Rewarded | `ca-app-pub-1239652378853704/7269664974` | Opt-in hint (feature not built yet) |

**Google's sample units for debug builds** (always use these while developing):

| Format | Sample ID |
|---|---|
| Native advanced | `ca-app-pub-3940256099942544/2247696110` |
| Adaptive banner | `ca-app-pub-3940256099942544/9214589741` |
| Interstitial | `ca-app-pub-3940256099942544/1033173712` |
| Rewarded | `ca-app-pub-3940256099942544/5224354917` |

---

## 3. Decide these first

1. **The paper units are named "Banner" but are *Native advanced*.** A native unit ID
   cannot be loaded by `AdView` — AdMob returns an error. The current
   `InlinePaperBanner` loads a *banner* with `PAPER_DETAIL_AD_UNIT_ID`
   (`…/9058902136`, a different unit that is not in your list). Either:
   - **(recommended)** replace it with the native slot in §5 and use
     `Discover_Paper_Detail_Banner_1/2`; or
   - keep the banner for ad 1 and create a real *Banner* unit for ad 2.
   Do not point `AdView` at a native unit ID.
2. **Advertising ID permission.** `AndroidManifest.xml` currently has
   `<uses-permission android:name="com.google.android.gms.permission.AD_ID" tools:node="remove" />`.
   With it removed, ads still serve but are not personalised, and revenue is lower. Keeping
   it removed is the privacy-friendlier choice and matches the "private, on-device" brand —
   but it is a product decision, and the **Play Console → App content → Advertising ID**
   declaration must match whatever you choose.
3. **Website and privacy policy.** `docs/index.html` says "100% on-device". Inference is;
   ads are the one network feature. `docs/privacy.html` must say that ads exist, which
   partner serves them, and how to open the ad privacy options.

---

## 4. One place for all unit IDs

Add a placement enum so no screen hard-codes an ID, and debug builds always get sample IDs.

`app/build.gradle.kts` — one `buildConfigField` per unit, in `defaultConfig` for the live
IDs and again in `buildTypes { debug { … } }` for the sample IDs (the paper one is already
done this way). Example for one unit:

```kotlin
// defaultConfig
buildConfigField("String", "AD_COLLECTION_DETAIL", "\"ca-app-pub-1239652378853704/1473191626\"")
// debug
buildConfigField("String", "AD_COLLECTION_DETAIL", "\"ca-app-pub-3940256099942544/2247696110\"")
```

`core/ads/AdPlacement.kt`:

```kotlin
internal enum class AdPlacement(val unitId: String) {
    CollectionDetail(BuildConfig.AD_COLLECTION_DETAIL),
    ModelDetail(BuildConfig.AD_MODEL_DETAIL),
    DownloadedModel(BuildConfig.AD_DOWNLOADED_MODEL),
    GameSetup(BuildConfig.AD_GAME_SETUP),
    PaperFirst(BuildConfig.AD_PAPER_1),
    PaperSecond(BuildConfig.AD_PAPER_2),
    BlogFirst(BuildConfig.AD_BLOG_1),
    BlogSecond(BuildConfig.AD_BLOG_2),
}
```

Banner, interstitial and rewarded IDs get their own `BuildConfig` fields
(`AD_CHAT_BANNER`, `AD_GAME_END`, `AD_GAME_HINT`) and are used by their own components.

Extend `PaperBannerConfigurationTest` (rename it `AdConfigurationTest`) so a **debug build
must use a `ca-app-pub-3940256099942544/…` ID for every field** and a release build must use
`ca-app-pub-1239652378853704/…`. That test is what stops a sample ID reaching production,
and your real ID reaching a debug device.

---

## 5. The reusable native ad slot

Every native placement uses one composable: `NativeAdSlot(placement, eligible)` in
`core/ads/NativeAdSlot.kt`. It must:

- render **nothing and take no space** until an ad has loaded (same pattern as the existing
  banner — a failed or empty slot must never leave a gap);
- go through `rememberAdConsent(eligible)` and the shared SDK initialisation that
  `InlinePaperBanner` already does (`PaperAdsSdk` → move it to a shared `AdsSdk` object);
- show an **"Ad"** badge, and use the card style of the screen it sits in;
- call `nativeAd.destroy()` when it leaves composition;
- only request while the screen is `RESUMED`.

Loading, in outline:

```kotlin
val loader = AdLoader.Builder(activity, placement.unitId)
    .forNativeAd { ad -> if (!disposed) nativeAd = ad else ad.destroy() }
    .withAdListener(object : AdListener() {
        override fun onAdFailedToLoad(error: LoadAdError) { nativeAd = null }
    })
    .withNativeAdOptions(NativeAdOptions.Builder().build())
    .build()
loader.loadAd(AdRequest.Builder().build())
```

Rendering: inflate `res/layout/native_ad_card.xml` (a `NativeAdView` root containing icon,
headline, body, `MediaView`, call-to-action button and an "Ad" label) inside `AndroidView`,
then register **every** asset view and call `view.setNativeAd(ad)`. If the asset views are
not registered, impressions and clicks are not counted and AdMob can flag the traffic.

Rules for the layout:
- Call-to-action is a normal button inside the card; never put it flush against an app
  button (see the spacing rule in §7).
- Keep the card height roughly 100–280 dp; do not stretch the media view to fill the screen.

---

## 6. Placement by placement

Each entry: **file → where → condition**. `eligible` always includes "online" (ads cannot
load offline, and an offline slot must stay collapsed).

### 6.1 Collection detail — `collection_detail_native`
- **File:** `feature/models/screens/CollectionDetailScreen.kt`, the `LazyColumn` near line 105.
- **Where:** replace `items(uiState.models …)` with `itemsIndexed` and emit one extra
  `item(key = "ad")` **after the 3rd model card** (index 3).
- **Condition:** only when the list has 4+ models. One ad per screen.

### 6.2 Model detail — `model_detail_native`
- **File:** `feature/models/screens/ModelDetailsScreen.kt`, `ModelDetailsContent`
  (`item { AboutCard(model) }` around line 337).
- **Where:** `item(key = "ad")` **right after `AboutCard`**, before the tags and the files card.
- **Why there:** the files card holds Download / Pause / Delete buttons; keep the ad a full
  section away from them.

### 6.3 Downloaded model detail — `downloaded_model_native`
- **File:** `feature/models/screens/DownloadedFileDetailScreen.kt`, `FileDetailContent`
  (the scrolling `Column` near line 217).
- **Where:** **between the info card and the buttons** (Start chat / Export / Delete), with
  **at least 24 dp of empty space above and below** the ad.
- **Why careful:** this screen has destructive buttons. An ad flush against *Delete* or
  *Start chat* produces accidental taps, which AdMob penalises.

### 6.4 Game setup — `game_setup_native`
- **File:** `feature/games/GameSetupKit.kt`, `GameSetupLayout`.
- **Where:** inside the scrolling column, **after `Rise(4) { HowToPlayCard(tile, rules) }`**.
  Wrap it as `Rise(5) { NativeAdSlot(AdPlacement.GameSetup, eligible) }`.
- **Never:** in `StartBar` (fixed at the bottom), and never on the "loading the model"
  state (`busy == true`). AdMob forbids ads on screens that only show loading or progress.
- **Condition:** hide it while `busy`, so the ad cannot appear under the start button.
- This one change covers all six games, because they all use `GameSetupLayout`.

### 6.5 Paper detail — two ads
- **File:** `feature/discover/DiscoverScreen.kt`, `DiscoverDetailScreen` (paper branch).
- **Ad 1** (`PaperFirst`): where `InlinePaperBanner` is today, directly under the abstract
  (line ~434). Replace that call.
- **Ad 2** (`PaperSecond`): **after the preview block and before the first
  `PaperResourcesSection`** (line ~460).
- **Condition:** `viewModel.feed == DiscoverFeed.PAPERS && online`. If the page is short
  (no preview and no resource sections), show **only ad 1**: two ads on a short page break
  AdMob's content-to-ad ratio.
- **Never:** over or beside the PDF reader (`PaperPdfScreen.kt`). Reading a paper is the
  product; the ad belongs on the detail page.

### 6.6 Blog article — two ads
- **File:** `feature/discover/ArticleReaderScreen.kt`, `ArticleBody` (`LazyColumn` near line 259).
- **Where:** insert `item(key = "ad-1")` after about **25%** of the blocks (at least after
  block 3) and `item(key = "ad-2")` after about **65%**.
- **Condition:** only when the article has **8+ blocks**; otherwise one ad, or none.
- **⚠ This breaks the reading position unless you change the index math.** Today the code
  treats `list index = block index + 1` in three places:
  `list.scrollToItem(state.startBlock + 1)` (line 89),
  `val first = (list.firstVisibleItemIndex - 1)` (line 96) and
  `currentBlock` (line 104). Once ad items sit in the list, those are wrong, the saved
  position drifts, and "minutes left" is off.
  Fix with one pure, tested function and use it in all three places:

  ```kotlin
  /** Maps between LazyColumn positions and article blocks when ads sit after blocks [adAfter]. */
  internal class ArticleAdLayout(private val adAfter: List<Int>) {   // sorted block indexes
      fun listIndexOfBlock(block: Int) = 1 + block + adAfter.count { it < block }
      fun blockAtListIndex(index: Int): Int { /* inverse; an ad row maps to the block before it */ }
  }
  ```
  Write the tests first (TDD): block→index→block round-trips with 0, 1 and 2 ads; an ad row
  resolves to the previous block; `scrollToItem` lands on the saved block with ads present.

### 6.7 Chat room — `chat_banner` (adaptive banner)
- **File:** `feature/chat/ChatRoomScreen.kt`. In the content `Column` (Scaffold body) add the
  banner **above the message-list `Box`**, i.e. directly under the top bar.
- **Not** above the input bar. The send button and keyboard live there; a banner next to
  them gets accidental taps.
- **Eligible only when all are true:** online, consent granted, **not generating a reply**,
  **keyboard closed**, **not in Voice Mode**, and at least one message exists. Collapse it
  (zero height) the moment any of these changes.
- Use `AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)`; refresh
  no faster than every 60 s (set in the AdMob console).
- **Do not build ads for Voice Mode** (`Routes.VOICE_MODE`). The mic is live, the screen is
  hands-free, and a video ad with sound would play over the conversation.

### 6.8 Game end — `game_end_interstitial`
- **Files:** the five `GameResultBanner(…, onPlayAgain)` call sites
  (`ConnectFourScreen`, `WordsScreen`, `RiddlesScreen`, `TwentyQuestionsScreen`,
  `PaperQuizScreen`) and the XO "Play again" button (`XoScreen.kt`, line ~330).
- **Where:** show the interstitial **when the player taps "Play again"** (a natural break),
  then start the next game when the ad closes. Never show it automatically when the game
  ends, never mid-game, never on game exit.
- **Cadence** (pure class `InterstitialCadence`, unit-tested):
  - not in the first session; not in the first 3 days after install;
  - at most **one every 3rd finished game** and **at least 3 minutes apart**;
  - skip if the ad is not already loaded — **never make the player wait for an ad**;
  - preload the next one right after one closes.
- Also set the AdMob frequency caps in the console on this unit.

### 6.9 Hint — `game_hint_rewarded`
- **There is no hint feature in the games yet**, so this unit has nothing to attach to.
  Build the hint first (Word Guess: reveal one letter; Connect Four: suggest a column;
  20 Questions: reveal a category), then gate it behind an **opt-in** "Watch a short ad for a
  hint" button.
- The reward is granted only in `onUserEarnedReward`. Never grant it on dismiss.
- Rewarded ads are always the player's choice; do not auto-offer one on failure.

---

## 7. Things that must hold everywhere

- **Consent first.** Nothing requests an ad until `rememberAdConsent(eligible)` is true.
- **Collapsed until loaded.** No placeholders, no "Loading ad…" text, no reserved gaps.
- **Label** every native ad "Ad".
- **No ads** on: onboarding, Settings, model loading or download progress, the PDF reader,
  Voice Mode, the splash, or during active gameplay and reply streaming.
- **Offline = no slot.** Cached screens must not show an empty ad frame.
- **Clean up.** Destroy `AdView` / `NativeAd` on dispose; pause/resume `AdView` with the lifecycle.
- **Don't ask for clicks.** No "tap the ad" wording, no arrows pointing at an ad.
- **Spacing.** Keep ads clear of buttons and tap targets (24 dp or more of padding). Google
  treats accidental clicks as invalid traffic and can limit or suspend the account.

---

## 8. Testing

1. Debug builds use sample IDs only (§2, §4) — verify with the config test.
2. Register your phone as a **test device** (the log prints the hash at the first request) so
   you can test even a release build without serving real ads.
3. **Never tap your own live ads.** Invalid traffic can disable the AdMob account.
4. Use **Ad Inspector** (AdMob SDK) on a debug build to check each unit loads and which
   network answered.
5. Check each placement: online, offline, ad failed to load, consent declined, rotated screen,
   dark theme, tablet width (the article column is capped at 720 dp).
6. Unit-test the logic, not the SDK: `AdPlacement` IDs per build type, `ArticleAdLayout`,
   `InterstitialCadence`, and the chat `eligible` rule. Run the usual three checks
   (`assembleDebug`, `testDebugUnitTest`, `lintDebug`) before pushing.

---

## 9. Before the first release with ads

- [ ] Every `BuildConfig` ad field is a live ID in release and a sample ID in debug (test passes).
- [ ] The two paper units are loaded as **native** ads (§3.1).
- [ ] **app-ads.txt** is live at the root of your developer website (the domain listed on
      Google Play). The AdMob line is:
      `google.com, pub-1239652378853704, DIRECT, f08c47fec0942fa0`
- [ ] Play Console: **Ads declaration** = "Yes, contains ads"; **Advertising ID** declaration
      matches the manifest (§3.2); **Data safety** form lists the ad data the SDK collects.
- [ ] `docs/privacy.html` and `docs/index.html` updated (§3.3).
- [ ] AdMob console: frequency caps on `game_end_interstitial` and `game_hint_rewarded`; set
      content ratings / block sensitive ad categories if you want to.
- [ ] Settings shows **Ad privacy options** in EEA/UK regions (UMP does this; already wired).
- [ ] Do not bump `versionCode` / `versionName` for this unless you are releasing.

---

## 10. Suggested build order

1. `AdPlacement` + `BuildConfig` fields + extended config test (§4).
2. `NativeAdSlot` + shared `AdsSdk`; swap the paper banner for the native slot (§5, §6.5).
3. Model detail, downloaded model, collection detail (§6.1–6.3) — simplest, no index math.
4. Game setup (§6.4) — one edit covers all six games.
5. Blog article with `ArticleAdLayout` (§6.6) — needs the tests-first index math.
6. Game-end interstitial with `InterstitialCadence` (§6.8).
7. Chat banner (§6.7) — last, with the strict eligibility rule.
8. Hint + rewarded (§6.9) — only if you want the feature.
