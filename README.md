# Notifix

LSPosed / Vector module (`libxposed` API 101/102) for **Android 16 & Android 17 AOSP ROMs** (verified on EvolutionX Android 16 & Android 17, SDK 36–37) that fixes notification sorting, heads-up popups, and status bar icon space:

1. **Dual Status Bar**: Adds a dedicated second row below the system status bar (Row 1 = clock & system icons; Row 2 = full-width notification icons with overflow dot `•`), pushing app windows down via real `WindowInsets.statusBars()`.
2. **Chronological Notification Sorting**: Pins ongoing, foreground-service, and media notifications on top, then sorts all remaining notifications by `postTime` (newest first) in a single headerless section.
3. **Heads-Up Newest Only**: Suppresses group summary heads-up popups so only the newest child notification appears as a compact heads-up card.

> [!IMPORTANT]
> **Compatibility:** This module is compatible with **Android 16 & Android 17 AOSP ROMs** (SDK 36–37). It hooks internal `system_server` and AOSP `com.android.systemui` classes/methods and will not work on older Android versions or heavily modified OEM ROMs (OneUI, HyperOS, ColorOS, etc.).

## Requirements
- **Android 16 or Android 17 AOSP-based ROM** (e.g., EvolutionX, LineageOS, Pixel AOSP)
- **Root** with **LSPosed** or **Vector** (`libxposed` API 101/102)

## How to Use

### 1. Install & Activate
1. Download `Notifix-v1.3.1.apk` from the [Releases](https://github.com/faisal3338/notifix/releases) page (or build from source) and install it.
2. Open **LSPosed Manager** (or **Vector**) → **Modules** → enable **Notifix**.
3. Ensure both required scopes are checked:
   - `com.android.systemui` (**System UI**) — required for Dual Status Bar, SystemUI sorting, and Heads-Up Newest Only.
   - `android` (**System Framework**) — required for `system_server` notification ranking sort.
4. Reboot your device (recommended so `android` / `system_server` loads cleanly), or restart SystemUI (`su -c killall com.android.systemui`).

### 2. Configure
Open **Notifix** from your app drawer (or from LSPosed/Vector Manager) to customize:
- **Enable Dual Status Bar** (on/off)
- **Row 2 Height** (`12–40 dp`, default `22 dp`)
- **Row 1 → Row 2 Gap** (`0–16 dp`, default `2 dp`)
- **Row 1 Top Offset** (`0–24 dp`, default `4 dp`)
- **Notification Icon Size** (`60–160%`, default `115%`)
- **Icon Spacing** (`0–12 dp`, default `3 dp`)
- **Max Notification Icons (Row 2)** (`4–30`, default `20`)
- **Sort Newest First** (on/off)
- **Heads-Up Newest Only** (on/off)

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

## Hooked Classes & Methods (Android 16 / Android 17 AOSP)
- **Dual Status Bar** ([DualStatusBarHook.kt](app/src/main/java/com/faisal/notifix/hooks/DualStatusBarHook.kt), scope `com.android.systemui`):
  - `com.android.systemui.statusbar.window.StatusBarWindowControllerImpl.getBarLayoutParamsForRotation(int)`
  - `com.android.systemui.statusbar.window.StatusBarWindowControllerImpl.apply(State)`
  - `com.android.systemui.statusbar.phone.PhoneStatusBarView.updateStatusBarHeight()`
  - `com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinderImpl.bind(...)` & `adjustVisibility` / `hideInitially` (with `CollapsedStatusBarFragment.onViewCreated` fallback on Android 16)
  - `com.android.systemui.statusbar.phone.NotificationIconContainer.onMeasure(int, int)` & `calculateIconXTranslations()`
  - `com.android.systemui.statusbar.notification.icon.ui.viewbinder.NotificationIconContainerStatusBarViewBinder.bindWhileAttached(NotificationIconContainer, int)`
- **Notification Sorting**:
  - `com.android.server.notification.RankingHelper.sort(ArrayList)` (`android` scope)
  - `com.android.systemui.statusbar.notification.collection.ShadeListBuilder.setSectioners(List)` (`com.android.systemui` scope)
  - `com.android.systemui.statusbar.notification.collection.ShadeListBuilder.applyNewNotifList()` (`com.android.systemui` scope)
- **Heads-Up Newest Only**:
  - `com.android.systemui.statusbar.notification.collection.coordinator.HeadsUpCoordinator.handlePostedEntry(PostedEntry, HunMutatorImpl, String)` (`com.android.systemui` scope, supports both 8-arg Android 16 and 9-arg Android 16 QPR / Android 17 `PostedEntry` constructors)

## Known Limitations
- **Portrait only**: Landscape falls back to the stock single-row status bar.
- **Lockscreen**: `KeyguardStatusBarView` is left stock; Row 2 only appears in the unlocked/home status bar.
- **SystemUI updates**: Hooked internal SystemUI classes/fields are verified against EvolutionX Android 16 & Android 17 (`SDK 36–37`) and may require signature updates on future Android releases.
