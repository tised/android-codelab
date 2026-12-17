# What's done

## Implemented behavior

The original Activities, ViewModels, and Room repository are retained. The app targets Android 16
(API 36), with Android 8.1 (API 27) as the minimum.

- Create a memo by entering its title/text and tapping the embedded map. The marker and geographic
  circle identify the selected location. The radius slider supports 10-1000 m, defaulting to 200 m.
  **Approved extension:** the selected radius controls arrival detection, rather than always using the
  challenge's fixed 200 m.
- The create map requires precise foreground location. If unavailable, it is replaced by a persistent
  explanation and a permission action. Once permitted, a loading indicator is shown while the map and
  initial location are prepared. The map centers on the current location if available; otherwise it
  remains usable for manual selection. Centering does not select a memo location.
- Create and detail fit the selected radius circle within the map viewport. Saving without a selected
  location shows a snackbar and keeps the memo form open.
- Home shows a persistent location-permission warning only when eligible memos have reminders that
  cannot work without location access. Saving with notifications disabled explicitly explains that
  alerts cannot appear until notifications are enabled. Missing background location is identified
  separately, with instructions to choose "Allow all the time" in location permissions.
- Detail shows the saved location/radius read-only. Delete requires confirmation. Completing or
  deleting a memo stops its reminder and removes its posted notification through background cleanup.
  In Show All, unchecking a completed memo reopens it and makes its reminder eligible again.
- A reminder fires on each detected entry, including if already inside when it becomes active.
  Previously delivered reminders are eligible again. Delivery does not mark the memo completed.
  Notifications show its title, the first 140 Unicode code points of its text (no added ellipsis),
  and a location icon. Each entry can alert again even if the notification remains visible.
  Tapping opens detail with a Home back stack.
- Up to 100 eligible reminders are monitored. Additional reminders wait oldest-first and activate
  when completion or deletion frees a slot. The overflow snackbar's **Don't show again**
  action persists in SharedPreferences; swiping it away does not suppress future sessions.
- On Save, missing access produces **Save anyway** / **Fix permissions**. Saving anyway retains an
  inactive reminder. The dialog identifies the next issue Fix will address and also warns when
  notifications are unavailable. Fix requests foreground precise location, background location, and notification
  access as supported by the Android version. A runtime permission can be requested again after an
  ordinary denial; previously requested permissions without a system rationale use Settings.
  On Android 11+, background location requires Settings. If notification permission is also missing,
  Fix requests it first; the user must select Fix again before background-location Settings opens.
  Returning with all required access completes the pending save automatically. Cancellation retains the draft.
- Existing memos are preserved. Legacy placeholder coordinates are migrated to an absent location,
  rather than creating reminders at `(0, 0)`. Newly selected `(0, 0)` is valid. Room schema export
  remains disabled and no entity indexes are declared. Migration tests construct legacy SQLite
  fixtures directly, then let Room validate the resulting schema. The database upgrades directly
  from the original version 1 to version 2; no intermediate development versions are supported.

## Providers and background processing

No API key or additional developer-local configuration is required beyond a normal Android SDK setup.
The map uses MapLibre Native with OpenStreetMap raster tiles. Its wrapper provides attribution,
an application-specific User-Agent, HTTP disk caching, and disables tile prefetch. Public OSM tiles
are best-effort and subject to the [tile usage policy](https://operations.osmfoundation.org/policies/tiles/);
a production rollout should evaluate a dedicated tile provider.

All third-party location/map types stay behind app-owned boundaries:

- `location/MemoMapController`: embedded map lifecycle, selection, and geographic radius display.
- `reminders/GeofenceGateway`: Google Play services geofence registration/removal.
- `reminders/MemoNotificationPublisher`: Android notification channel, content, and navigation.
- `reminders/GeolocationNotificationManager`: eligibility, repeat-on-entry delivery, cleanup, and the 100-slot queue.
- `reminders/ReminderReconcileWorker`: persistent, serialized WorkManager requests with bounded
  backoff retries. It does not poll device location.
- `reminders/GeofenceTransitionReceiver`: one receiver for arrival, reboot, package replacement, and
  location-provider recovery events. It uses bounded coroutine awaiting to persist work before finishing.
- `reminders/ReminderPreferences`: registration-attempt bookkeeping and the explicit warning opt-out.

Repository mutations schedule reconciliation only after committing. Application startup and returning
to Home/detail also reconcile; reboot forces re-registration. Registration attempts are persisted
before calling the provider, so interrupted operations can be retried or removed. Completion updates
only its own database column and cannot overwrite notification-delivery state from a stale list item.
A saved creation token deduplicates save retries within the synchronized repository; it has no index.
The DAO retains the original `OnConflictStrategy.REPLACE` insert policy; completion and delivery
still use targeted updates instead of replacing stale memo snapshots.

`notifiedAt` retains the first successful delivery time for compatibility; it no longer prevents
subsequent entries from triggering reminders.

## Platform limitations

- Google Play services, precise/background location, enabled device location, and an enabled
  notification channel are required. Unsupported devices and blocked access are surfaced in the UI;
  no continuous foreground service or non-Google tracking fallback is provided.
- Android controls delivery timing. Background geofences can be delayed by minutes, and OEM battery
  restrictions or poor connectivity/location accuracy can delay or prevent events. A 10 m radius is
  accepted but is not a precision guarantee; Android recommends roughly 100-150 m or larger.
- Ordinary process death/background operation is supported; force-stopping the app prevents
  guaranteed recovery until the user launches it again. Reboot restoration runs after unlock.
  Uninstalling or clearing app data removes local memos.
- Notification posting and database writes cannot be one atomic transaction. Stable notification
  identities replace the previous notification for a memo, but duplicate events or retries can
  produce additional alerts.
- Maps use Web Mercator; coordinates near the geographic poles are displayed at the projection edge.
  There is no bulk/offline tile download or guarantee of offline geofence detection.

## Verification

Use JDK 21 and an Android SDK with API/build tools 36:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
./gradlew :app:connectedDebugAndroidTest
```

Unit coverage includes radius/coordinate boundaries, geographic circle distances, repeat-on-entry
eligibility, duplicate/stale events, the 100/101-reminder boundary and promotion, registration/removal
failures, permission-related save states, save deduplication, notification content/navigation, and
the warning preference. Instrumentation covers migrations, fractional coordinate persistence,
completion/deletion, draft restoration, missing-location validation, save-anyway, and detail deletion.
The save-anyway UI test requires at least one unavailable reminder capability; otherwise it is skipped.

For end-to-end geofence acceptance on a Google Play-enabled emulator/device:

1. Enable precise location, background location ("Allow all the time"), and notifications using the
   app's Fix permissions flow. Save a memo at a known map coordinate.
2. Move outside its radius, background the app, then enter the radius. In the emulator, use Extended
   Controls > Location, or `adb emu geo fix LONGITUDE LATITUDE`. Allow for provider delivery latency.
3. Check title, the 140-code-point excerpt, icon, and notification tap/back navigation. Leave the
   radius and re-enter; check for another alert, including while the first notification is visible.
   Check that the memo remains open.
4. Repeat with a fresh memo after ordinary process death (`adb shell am kill com.sap.codelab` while
   backgrounded) and after reboot/unlock, without force-stopping or clearing the app.
5. Deny/re-enable permissions or block/unblock the channel; verify Save anyway and automatic saving
   after returning from Settings. Check low-radius accuracy on real hardware rather than assuming
   emulator success proves it.
6. With more than 100 eligible memos, verify the pending warning, temporary dismissal, persistent
   opt-out, and promotion after completion/deletion. Completed memos must not count toward the limit;
   previously notified memos remain eligible.
