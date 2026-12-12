# TinyModels ad integration: implementation and verification

Implemented in the local `ads` checkout following [ADS_INTEGRATION.md](ADS_INTEGRATION.md). Astra 6.3 implemented the shared native-ad stack and native placements; the chat and game replay formats, release notes, and combined checks were completed alongside that work. No commits, pushes, console changes, or releases were made.

## Placements

| Screen | Format and placement |
| --- | --- |
| Paper Detail | Two Native Advanced slots on the details screen: after metadata, and after the abstract/preview area. The intervening actions and original-source link keep them separate even without preview or resources. The PDF reader has no ads. |
| Collection Detail | Native card after model 3, only for collections with at least 4 models. |
| Model Detail | Native card after About, away from file actions; hidden during queued or active downloads. |
| Downloaded Model Detail | Native card below all three buttons (Start chat, Export, Delete), with at least 24 dp before the ad. Hidden during model loading, export, and deletion. |
| Game Setup | Native card after How to Play on the shared setup layout, not on the fixed start bar or during loading. |
| Blog Detail | Two Native Advanced slots on the Discover detail screen, one after metadata and one after the summary/preview area. The article reader itself is ad-free. |
| Chat room | Banner disabled for now. The screen does not mount or request it; the implementation and unit configuration remain available for a future re-enable. |
| Game results | Interstitial only on **Play again** across all six games, and only if one is already loaded. The first app process session and first three days after installation are ad-free for this placement. At most every third finished game and at least three minutes apart. A missing or failed ad does not delay replay. |

The rewarded unit is configured but not shown. No existing free hint was put behind an ad, and no optional rewarded-hint feature was added.

## Implementation

- Centralized ad unit IDs in `BuildConfig` and `AdPlacement`. Debug uses Google sample app and unit IDs; release uses the TinyModels IDs. The manifest continues to remove the Android advertising-ID permission.
- Reused the existing UMP consent flow, network monitor, and shared SDK initialization. Native cards reserve no space until creative is available and clean up on disposal. Native cards render registered SDK assets with localized ad attribution and room for AdChoices.
- Stored game cadence locally and invalidated any preloaded replay ad when ad privacy options open. No game or chat content is passed to AdMob.
- Updated the README and developer website disclosures. Added `docs/app-ads.txt` with the publisher entry; this project copy is not proof that the public hostname root serves it.

## Verification

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug \
  -Pandroid.experimental.disableJdkImageTransform=true
```

- Debug APK assembled. Full debug unit suite reported **1,080 passing, 1 skipped, 0 failures**. Debug lint passed.
- Regression checks cover ad IDs, native slot eligibility, chat staying banner-free, the requested detail placements, and replay cadence. The new placement checks were observed failing against the old layout before passing.
- Inspected generated debug and release configuration: all 11 IDs in each variant use the expected units for their formats. The merged debug and release manifests use the expected app IDs and both omit the advertising-ID permission. The project does not expose a `testReleaseUnitTest` task, so release IDs were checked directly rather than through a release JVM test task.
- No device installation, live impressions, or Ad Inspector testing was performed.

## Before publishing

1. On a device with test ads, verify online/offline, unavailable creative, UMP choices, rotation, dark theme, tablet width, and TalkBack. Check both detail screens with all eligible slots, the banner-free chat room, and a qualifying Play again transition. Never tap a live production ad.
2. Confirm [app-ads.txt at the public hostname root](https://support.google.com/admob/answer/9776740/resolve-issues-with-app-ads-txt). The [current Play listing](https://play.google.com/store/apps/details?id=com.ai.tinymodels) links the developer site on `vengateshk18.github.io`; make sure `https://vengateshk18.github.io/app-ads.txt` serves or redirects to the entry. Publishing only under `/TinyModels/` does not satisfy the root check.
3. Publish the updated privacy policy and update the Play listing’s existing “no ads” copy. Update the Ads, Advertising ID, and Data safety declarations; see the [Google Mobile Ads SDK data disclosure guide](https://developers.google.com/admob/android/privacy/play-data-disclosure). Review the Play target-audience and ad settings before release.
4. In AdMob, set the interstitial frequency cap, and confirm the regional ad privacy form is published. Console settings were not changed. If the chat banner is enabled later, set its refresh to 60 seconds or slower.
