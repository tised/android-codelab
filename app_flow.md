# App flow

This app stores memos locally and can remind the user when they enter a selected area. It targets
Android 16 (API 36) and supports Android 8.1 (API 27) and later. The entry point is
[`Home`](app/src/main/java/com/sap/codelab/view/home/Home.kt).

For the detailed registration, delivery, recovery, and debugging sequence, see
[`REMINDER_FLOW.md`](REMINDER_FLOW.md).

## End-to-end flow

```text
App starts -> Hilt supplies dependencies -> WorkManager queues reconciliation
    |
    v
Home -> Create memo -> select map location and radius -> save
  ^                                         |
  |                                         v
  +--- Room observable data <- Repository <- CreateMemoViewModel
                                  |
                                  v
                       WorkManager reconciles geofences
                                  |
               Google Play services detects entry
                                  |
                                  v
                     Receiver -> worker -> notification
                                              |
                                              v
                                         Memo details
```

The database save and geofence registration are separate: a successful save does not guarantee
that a geofence has already been registered. A notification opens the saved memo's detail screen.

## Screens and user actions

### Home

[`HomeViewModel`](app/src/main/java/com/sap/codelab/view/home/HomeViewModel.kt) observes memos from
the repository. Home initially shows open memos; **Show All** includes completed ones. Tapping a
row opens its details. Checking a memo completes it; in Show All, unchecking reopens it. Updates
run off the main thread and are serialized by the ViewModel. Database errors are shown in the UI.
The floating action button opens the create screen.

### Create

[`CreateMemo`](app/src/main/java/com/sap/codelab/view/create/CreateMemo.kt) and
[`CreateMemoViewModel`](app/src/main/java/com/sap/codelab/view/create/CreateMemoViewModel.kt)
manage the form, map, permissions, and save state. The ViewModel uses `SavedStateHandle` to retain
the draft and creation token across recreation and retry an interrupted save.
System Back and the app-bar back button ask before discarding entered title, text, or a selected
location; a changed radius alone does not prompt. While a save is in progress, both keep the screen
open until it finishes.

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

### Permissions and reminder behavior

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

### Existing data

- Existing memos are preserved. Legacy placeholder coordinates are migrated to an absent location,
  rather than creating reminders at `(0, 0)`. Newly selected `(0, 0)` is valid. Room schema export
  remains disabled and no entity indexes are declared. Migration tests construct legacy SQLite
  fixtures directly, then let Room validate the resulting schema. The database upgrades directly
  from the original version 1 to version 2; no intermediate development versions are supported.

### Detail

[`ViewMemo`](app/src/main/java/com/sap/codelab/view/detail/ViewMemo.kt) displays the memo and its
location without allowing edits. Its ViewModel observes repository data, reports loading/deletion
errors, and deletes only after the user confirms. If the memo no longer exists, the screen closes.
It also shows reminder readiness and offers a permission-fix action where applicable.

## Data and background flow

[`Memo`](app/src/main/java/com/sap/codelab/model/Memo.kt) is a Room entity containing the memo text,
optional coordinates, completion flag, radius, first notification time, and creation token.
[`Database`](app/src/main/java/com/sap/codelab/repository/Database.kt) owns the Room schema and
migration; [`MemoDao`](app/src/main/java/com/sap/codelab/repository/MemoDao.kt) performs queries.
The injected [`IMemoRepository`](app/src/main/java/com/sap/codelab/repository/IMemoRepository.kt)
exposes these operations to the ViewModels and reminder manager. Room `Flow`s update the screens
as data changes.

After save, completion, deletion, or recording a first notification, an application-scoped Room
observer requests background reconciliation. Startup, screen resume, permission changes, and receiver events also
enqueue it. WorkManager stores the requests; Play services monitors registered geofences and sends
entry events to the receiver. The worker asks the manager to recheck the memo, update registrations,
and post or cancel notifications as appropriate.

## Dependency injection

[`App`](app/src/main/java/com/sap/codelab/repository/App.kt) is the `@HiltAndroidApp` application.
[`AppModule`](app/src/main/java/com/sap/codelab/di/AppModule.kt) provides the application graph:

- One Room database and `IMemoRepository`, observed by `ReminderChangeObserver` to enqueue work.
- One `GeofenceGateway` backed by Play services, `ReminderNotifications` backed by the Android
  notification publisher, `ReminderPreferences`, `ReminderCapabilities`, and reminder manager.
- The IO dispatcher and a `CurrentLocationProvider` backed by Play services. The create screen obtains the location
  provider on demand.
- A singleton [`ReminderStatus`](app/src/main/java/com/sap/codelab/reminders/ReminderStatus.kt)
  flow, injected into the worker and the screens that display reminder status.

Hilt injects the three activities and their `@HiltViewModel` ViewModels, including the create
ViewModel's `SavedStateHandle`. WorkManager creates
the `@HiltWorker` through `HiltWorkerFactory`, configured by `App`; the manifest removes
WorkManager's default AndroidX Startup initializer so that this factory is used. WorkManager
supplies the worker context and parameters; Hilt supplies the manager and shared status.

The UI-owned map controller and permission controller are still constructed by the screens because
they require screen-specific views, lifecycle owners, or callbacks. DI does not change the
reminder mutex, work queue policy, permission rules, or the database schema.

## Map and reminder providers

No API key or additional developer-local configuration is required beyond a normal Android SDK setup.
The map uses MapLibre Native with OpenStreetMap raster tiles. Its wrapper provides attribution,
an application-specific User-Agent, HTTP disk caching, and disables tile prefetch. Public OSM tiles
are best-effort and subject to the [tile usage policy](https://operations.osmfoundation.org/policies/tiles/);
a production rollout should evaluate a dedicated tile provider.

The app uses app-owned boundaries for its main location and reminder operations:

- `location/MemoMapController`: embedded map lifecycle, selection, and geographic radius display.
- `reminders/GeofenceGateway`: Google Play services geofence registration/removal.
- `reminders/MemoNotificationPublisher`: Android notification channel, content, and navigation.
- `reminders/GeolocationNotificationManager`: eligibility, repeat-on-entry delivery, cleanup, and the 100-slot queue.
- `reminders/ReminderReconcileWorker`: persistent, serialized WorkManager requests with bounded
  backoff retries. It does not poll device location.
- `reminders/GeofenceTransitionReceiver`: one receiver for arrival, reboot, package replacement, and
  location-provider recovery events. It uses bounded coroutine awaiting to persist work before finishing.
- `repository/ReminderRepository`: registration-attempt and posted-notification bookkeeping in Room.
- `reminders/ReminderPreferences`: the explicit warning opt-out.

Room emissions after repository mutations schedule reconciliation; rapid changes may be combined, and
process termination before observation may delay recovery until a later startup or boot. Application
startup and returning to Home/detail also reconcile; reboot forces re-registration. Registration attempts are persisted
before calling the provider, so interrupted operations can be retried or removed. Completion updates
only its own database column and cannot overwrite notification-delivery state from a stale list item.
A saved creation token deduplicates save retries within the synchronized repository; it has no index.
The DAO retains the original `OnConflictStrategy.REPLACE` insert policy; completion and delivery
still use targeted updates instead of replacing stale memo snapshots.

`notifiedAt` retains the first successful delivery time for compatibility; it no longer prevents
subsequent entries from triggering reminders.

## Dependencies and build tools

The source of truth for versions and direct dependencies is
[`app/build.gradle`](app/build.gradle) and [`build.gradle`](build.gradle). These lists describe
the current configuration; they do not imply every dependency was introduced by this feature.

| Dependency | Version | Purpose |
|---|---:|---|
| Android Gradle Plugin / Kotlin Gradle plugin | 8.12.2 / 2.2.10 | Build the Android app and Kotlin code |
| Kotlin Symbol Processing (KSP) plugin | 2.2.10-2.0.2 | Run the Room and Hilt code generators |
| AndroidX Core KTX | 1.17.0 | Android APIs and Kotlin helpers |
| AppCompat | 1.7.1 | Compatible activity and UI support |
| ConstraintLayout | 2.2.1 | Screen layouts |
| Material Components | 1.12.0 | Material UI components |
| MapLibre Android SDK | 11.8.0 | Embedded interactive and read-only maps |
| OkHttp | 4.12.0 | Map tile HTTP client and disk cache |
| Google Play services Location | 21.3.0 | Current location and geofence registration/events |
| WorkManager KTX | 2.10.1 | Persistent reconciliation requests and retries |
| Hilt Android, Gradle plugin and compiler | 2.57.1 | Dependency graph, Android injection, and generated bindings |
| AndroidX Hilt Work and compiler | 1.3.0 | Construct injected WorkManager workers |
| Lifecycle runtime, ViewModel, LiveData KTX, and ViewModel SavedState | 2.9.3 | Lifecycle-aware UI, ViewModels, and restored draft state |
| Room runtime, KTX, and compiler | 2.7.2 | SQLite persistence, observable queries, and generated DAO code |
| Kotlin coroutines core and Android | 1.10.2 | Asynchronous work, flows, and Android coroutine dispatchers |

`app/libs/*.jar` is also included if present. Test dependencies are JUnit 4.13.2, coroutines-test
1.10.2, and Robolectric 4.16 for local tests, plus AndroidX Test JUnit 1.3.0 and Espresso 3.7.0
for instrumented tests.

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
