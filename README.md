# Notifix

LSPosed / Vector module (`libxposed` API 101/102) for **Android 16 AOSP ROMs** (built and verified on EvolutionX Android 16) that fixes notification sorting, heads-up popups, and status bar icon space:

1. **Dual Status Bar**: Adds a dedicated second row below the system status bar (Row 1 = clock & system icons; Row 2 = full-width notification icons with overflow dot `•`), pushing app windows down via real `WindowInsets.statusBars()`.
2. **Chronological Notification Sorting**: Pins ongoing, foreground-service, and media notifications on top, then sorts all remaining notifications by `postTime` (newest first) in a single headerless section.
3. **Heads-Up Newest Only**: Suppresses group summary heads-up popups so only the newest child notification appears as a compact heads-up card.

> [!IMPORTANT]
> **Compatibility:** This module **only works on Android 16 AOSP ROMs** (SDK 36). It hooks internal `system_server` and AOSP `com.android.systemui` classes/methods and will not work on older Android versions or heavily modified OEM ROMs (OneUI, HyperOS, ColorOS, etc.).

## Requirements
- **Android 16 AOSP-based ROM** (e.g., EvolutionX, LineageOS, Pixel AOSP)
- **Root** with **LSPosed** or **Vector** (`libxposed` API 101/102)

## How to Use

### 1. Install & Activate
1. Download `Notifix-v1.0.0.apk` from the [Releases](https://github.com/faisal3338/notifix/releases) page (or build from source) and install it.
2. Open **LSPosed Manager** (or **Vector**) → **Modules** → enable **Notifix**.
3. Ensure both required scopes are checked:
   - `com.android.systemui` (**System UI**) — required for Dual Status Bar, SystemUI sorting, and Heads-Up Newest Only.
   - `android` (**System Framework**) — required for `system_server` notification ranking sort.
4. Reboot your device, or restart SystemUI (`su -c killall com.android.systemui`).

### 2. Configure
Open **Notifix** from your app drawer (or from LSPosed Manager) to customize:
- **Enable Dual Status Bar** (on/off)
- **Row 2 Height** (`16–40 dp`, default `24 dp`)
- **Max Notification Icons (Row 2)** (`4–30`, default `20`)
- **Sort Notifications Newest First** (on/off)
- **Heads-Up Newest Notification Only** (on/off)

Tap **Apply & Restart SystemUI** after changing settings to apply them immediately.

## Building from Source
```bash
./gradlew assembleRelease
```
The release APK is generated at `app/build/outputs/apk/release/app-release.apk`.

### Emergency Disable / Recovery
- Disable Dual Status Bar without uninstalling:
  ```bash
  adb shell touch /data/local/tmp/dual_status_bar_disabled
  adb shell su -c "killall com.android.systemui"
  ```
- Or disable **Notifix** in LSPosed Manager and reboot.

## Hooked Classes & Methods (Android 16 / EvolutionX)
- **Dual Status Bar** ([DualStatusBarHook.kt](app/src/main/java/com/faisal/notifix/hooks/DualStatusBarHook.kt), scope `com.android.systemui`):
  - `com.android.systemui.statusbar.window.StatusBarWindowControllerImpl.getBarLayoutParamsForRotation(int)`
  - `com.android.systemui.statusbar.window.StatusBarWindowControllerImpl.apply(State)`
  - `com.android.systemui.statusbar.phone.PhoneStatusBarView.updateStatusBarHeight()`
  - `com.android.systemui.statusbar.phone.fragment.CollapsedStatusBarFragment.onViewCreated(View, Bundle)`
  - `com.android.systemui.statusbar.phone.NotificationIconContainer.onMeasure(int, int)`
  - `com.android.systemui.statusbar.phone.NotificationIconContainer.calculateIconXTranslations()`
  - `com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinderImpl.adjustVisibility(View, VisibilityModel)`
- **Notification Sorting**:
  - `com.android.server.notification.RankingHelper.sort(ArrayList)` (`android` scope)
  - `com.android.systemui.statusbar.notification.collection.ShadeListBuilder.setSectioners(List)` (`com.android.systemui` scope)
  - `com.android.systemui.statusbar.notification.collection.ShadeListBuilder.applyNewNotifList()` (`com.android.systemui` scope)
- **Heads-Up Newest Only**:
  - `com.android.systemui.statusbar.notification.collection.coordinator.HeadsUpCoordinator.handlePostedEntry(PostedEntry, HunMutatorImpl, String)` (`com.android.systemui` scope)

## Known Limitations
- **Portrait only**: Landscape falls back to the stock single-row status bar.
- **Lockscreen**: `KeyguardStatusBarView` is left stock; Row 2 only appears in the unlocked/home status bar.
- **SystemUI updates**: Hooked internal SystemUI classes/fields are verified against EvolutionX Android 16 (`SDK 36`) and may require signature updates on future Android releases.
