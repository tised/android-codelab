# Location reminder flow

The app does **not** schedule a notification for a particular time. It registers a geographic
area with Google Play services. When Play services reports that the device entered that area,
the app receives an event and posts the notification.

Most coordination lives in the `reminders` package, but saving a memo, requesting permissions,
and updating the UI involve classes elsewhere too.
For the complete app, screens, data flow, and dependency list, see [app flow](app_flow.md).

## How Hilt wires the reminder flow

The arrows below represent runtime calls and events, not dependency construction. Hilt creates
the graph separately:

```text
App (@HiltAndroidApp)
  -> HiltWorkerFactory -> ReminderReconcileWorker
  -> AppModule (SingletonComponent)
       -> Room Database -> IMemoRepository / Repository
       -> GeofenceGateway / PlayServicesGeofenceGateway
       -> ReminderNotifications / MemoNotificationPublisher
       -> ReminderPreferences
       -> ReminderCapabilities -> notification publisher
       -> GeolocationNotificationManager -> repository, gateway, notifications,
                                            preferences, capabilities

ReminderStatus (@Singleton) -> worker, Home, ViewMemo
@HiltViewModel ViewModels -> IMemoRepository
```

[`AppModule.kt`](app/src/main/java/com/sap/codelab/di/AppModule.kt) provides one instance per
application component for the database, repository, gateway, notification publisher, preferences,
capabilities, and manager. `ReminderStatus` is also application-scoped. The repository receives its
database during construction. An application-scoped observer collects Room's memo flow and enqueues
reconciliation when it emits.

[`App.kt`](app/src/main/java/com/sap/codelab/repository/App.kt) configures WorkManager with
`HiltWorkerFactory` and enqueues the startup reconciliation. The manifest disables WorkManager's
default Startup initializer so the app's configuration is used. WorkManager supplies the
`@Assisted` context and worker parameters, and Hilt supplies the manager and shared status to the
`@HiltWorker`. The three activities use `@AndroidEntryPoint`; their `@HiltViewModel` ViewModels
receive the shared repository. Hilt also supplies the create ViewModel's `SavedStateHandle` and
the IO dispatcher used by the create and home ViewModels.

The create screen also receives `ReminderCapabilities` and an on-demand
`CurrentLocationProvider`. Home receives capabilities, preferences, and status; Details receives
capabilities and status. The screen-owned map and permission controllers are constructed with
their screen-specific views, lifecycle, and callbacks rather than supplied as singletons.

## The complete flow

```text
User saves memo
    |
    v
CreateMemoViewModel -> Repository -> Room database
                                       |
                         ReminderChangeObserver
                                       |
                                       v
                           ReminderReconcileWorker
                                       |
                                       v
                       GeolocationNotificationManager
                         |                 |
                         |                 +-- checks capabilities
                         v
                  PlayServicesGeofenceGateway
                         |
                         v
           Google Play services monitors the area
                         |
                  device enters area
                         v
               GeofenceTransitionReceiver
                         |
                         v
               ReminderReconcileWorker
                         |
                         v
             GeolocationNotificationManager
                         |
                         v
               MemoNotificationPublisher
                         |
                         v
                   Android notification
```

There are **two separate phases**:

1. **Registration:** tell Play services which areas to monitor.
2. **Delivery:** receive an entry event and show a notification.

The same worker and manager participate in both.

## 1. The user creates and saves a memo

### `CreateMemo`

[`CreateMemo.kt`](app/src/main/java/com/sap/codelab/view/create/CreateMemo.kt) owns the create
screen.

The user enters a title and description, selects a location on the map, and chooses a radius.
The allowed radius is **10-1,000 metres**, with **200 metres** as the default. The limits are
defined in [`MemoLocation.kt`](app/src/main/java/com/sap/codelab/location/MemoLocation.kt).

There is an important distinction between:

- **The device's current location**, which can be used to center the map.
- **The selected memo location**, which is the point the user taps on the map.

Centering the map on the current location does **not** automatically select a reminder location.
A location must be selected before the memo can be saved.

When the user taps Save, `CreateMemo` checks the draft before starting the reminder-permission
flow. If no location is selected and precise location permission is missing, it shows the
location-permission message. If precise permission is available but no location is selected, it
asks the user to select a location. A missing location still prevents saving; **Save anyway**
applies to a valid draft whose reminder requirements are incomplete.

For a valid draft, `CreateMemo` asks `ReminderCapabilities` whether the requirements for
reminders are currently met.

### `ReminderCapabilities`

[`ReminderCapabilities.kt`](app/src/main/java/com/sap/codelab/reminders/ReminderCapabilities.kt)
answers: can the app currently register and deliver reminders?

`missingReason()` checks, in order:

1. Google Play services is available.
2. Precise foreground location permission is granted.
3. Background location permission is granted on Android 10 and later.
4. Notification permission is granted on Android 13 and later.
5. App notifications and the reminder channel are enabled.
6. Device location services are enabled.

It returns the string-resource ID for the **first** missing requirement, or `null` if all checks
pass. It does not request permissions itself; it only inspects the current state.

### `ReminderPermissionController`

[`ReminderPermissionController.kt`](app/src/main/java/com/sap/codelab/view/create/ReminderPermissionController.kt)
handles permission requests and navigation to Android Settings.

If something is missing when the user saves, the create screen offers:

- **Save anyway:** save the memo, but its reminder remains inactive until requirements are
  satisfied and reconciliation runs.
- **Fix permissions:** guide the user through the missing permission or settings.

On Android 13 and later, if both background location and notification permission are missing,
Fix requests notification permission first. The user can then review the background-location
explanation and choose Fix again; Settings does not open automatically after the notification
grant. Background location can be requested at runtime on Android 10; Android 11 and later
require the user to enable it in Settings. Foreground location and notification permissions use
runtime requests when available, with Settings as a fallback. The controller also supports a
precise-location upgrade when only approximate location was granted.

The same controller is used by Create, Home, and Details. After notification permission is
granted while background location is still missing, Create returns to its reminder dialog,
Home refreshes its warning, and Details refreshes its status. The user chooses Fix again to
continue.

When the required conditions are met through that flow, the pending save can continue.

### `CreateMemoViewModel`

[`CreateMemoViewModel.kt`](app/src/main/java/com/sap/codelab/view/create/CreateMemoViewModel.kt)
holds the draft and performs the save.

Before saving, it checks that:

- Title and description are not blank.
- A valid latitude and longitude have been selected.
- The radius is within the allowed range.

It then creates a `Memo` and calls:

```kotlin
repository.saveMemo(memo)
```

The database work runs on `Dispatchers.IO`. The view model also keeps a creation token so a retry
of the same draft does not normally insert a duplicate memo.

**Saving the memo is not the same as successfully registering the geofence.** Registration
happens asynchronously afterward.

## 2. The memo is stored

### `Memo`

[`Memo.kt`](app/src/main/java/com/sap/codelab/model/Memo.kt) is the Room database entity.

| Field | Meaning |
|---|---|
| `id` | Database ID, also used to identify the geofence |
| `reminderLatitude` / `reminderLongitude` | Center of the reminder area |
| `radiusMeters` | Radius of the area |
| `isDone` | Whether the memo has been completed |
| `notifiedAt` | Time of the first successful notification post, if any |

Its `isReminderEligible` property currently requires:

- The memo is **not completed**.
- Its location exists and is valid.
- Its radius is within the permitted range.

The repeat-reminder change removed `notifiedAt == null` from this eligibility check. Therefore,
a previously notified memo can remain eligible.

### `Repository` and Room

[`Repository.kt`](app/src/main/java/com/sap/codelab/repository/Repository.kt) writes the memo
through the Room DAO, [`MemoDao.kt`](app/src/main/java/com/sap/codelab/repository/MemoDao.kt).

Saving, completing, deleting, or marking a memo as notified invalidates Room's memo query. The
application-scoped observer collects the query and enqueues reconciliation for its emissions.

### Application setup

[`AppModule.kt`](app/src/main/java/com/sap/codelab/di/AppModule.kt) supplies the shared repository
and reminder dependencies through Hilt:

- `MemoNotificationPublisher`
- `ReminderCapabilities`
- `PlayServicesGeofenceGateway`
- `ReminderPreferences`
- `GeolocationNotificationManager`

The observer connects the repository's Room flow to the worker:

```text
Repository.observeAll -> ReminderChangeObserver -> ReminderReconcileWorker.enqueue(...)
```

The observer requests a **reconciliation** after Room emits the changed state. Room can combine
rapid changes; reconciliation reads the latest database state. The initial emission also schedules
work, in addition to the explicit startup request. The observer logs and retries SQLite and
illegal-state failures. If the process stops before an emission is handled, startup or boot
reconciliation provides a later recovery opportunity.
[`App.kt`](app/src/main/java/com/sap/codelab/repository/App.kt) configures WorkManager with
Hilt's worker factory and enqueues reconciliation at startup. `Home` and the detail screen enqueue
it when they resume. Hilt also injects the screen ViewModels and their shared repository.

## 3. Reconciliation is scheduled with WorkManager

### What reconciliation means

Reconciliation means comparing the reminders the app wants to monitor with the geofences it
believes are currently registered, then making the registered set match. It may also process
one or more geofence-entry events passed to it.

### `ReminderReconcileWorker`

[`ReminderReconcileWorker.kt`](app/src/main/java/com/sap/codelab/reminders/ReminderReconcileWorker.kt)
is a `CoroutineWorker`.

Its `enqueue()` method creates a **one-time WorkManager request**. This request is for background
processing; it is **not the future location notification itself**.

All these requests use the same unique-work name:

```text
memo-reminder-reconciliation
```

The policy is `APPEND_OR_REPLACE`, so requests are generally chained rather than simply
overwriting one another.

A work request can carry:

- `force`: re-register desired geofences even when the app's bookkeeping says they are already
  registered.
- `entered`: memo IDs reported by a geofence-entry event.

When it runs, the worker calls:

```kotlin
reminders.reconcile(force, enteredIds)
```

It stores the returned missing-capability status in the shared `ReminderStatus` flow, which the
UI can observe.

For certain registration, database, or bookkeeping failures, the worker logs an error and asks
WorkManager to retry, with exponential backoff starting at 15 seconds and a bounded retry count.
A successful enqueue does not mean registration has already finished.

## 4. The manager decides which geofences should exist

### `GeolocationNotificationManager`

[`GeolocationNotificationManager.kt`](app/src/main/java/com/sap/codelab/reminders/GeolocationNotificationManager.kt)
is the central coordinator.

Its `reconcile()` method does two main things:

1. Handles any entry events passed in through `enteredIds`.
2. Reconciles the desired set of geofences.

A coroutine `Mutex` serializes calls to this manager within the app process.

### Choosing reminders

For registration, the manager reads all memos and uses `reminderCandidates()`:

```text
all memos
  -> keep eligible memos
  -> sort by ID, oldest first
  -> take at most 100
```

For each selected memo, it builds a `ReminderRegion` containing the memo ID, latitude, longitude,
and radius.

The limit is defined as `MAX_ACTIVE_REMINDERS = 100`. If there are 101 eligible memos, the
oldest 100 are selected and the last one waits. Once a selected memo is completed or deleted,
reconciliation can promote the next one.

**Delivery no longer frees a slot.** An open memo remains eligible and continues occupying its
place after it notifies.

If a required capability is missing, the manager's desired set is empty. It attempts to remove
the geofences it has recorded as registered. When capabilities are restored and reconciliation
runs again, eligible reminders can be registered again.

### `ReminderRepository`

[`ReminderRepository.kt`](app/src/main/java/com/sap/codelab/repository/ReminderRepository.kt)
persists bookkeeping in the Room `reminder_bookkeeping` table. Existing registration and
posted-notification records are imported from SharedPreferences when the database is upgraded.

For geofences, it records separate fields for:

```text
latitude, longitude, radius
```

The manager compares the desired regions to these stored values:

- A stored registration that is no longer desired is removed.
- A desired registration that is missing, pending, or has different values is added.
- An unchanged registration is normally left alone.
- With `force = true`, desired registrations are added again.

Before adding a geofence, it records the attempt as **pending**. After Play services confirms the
call, it records it as confirmed. This helps the app retry or clean up an uncertain registration
if the process stops in the middle.

These records are the app's **bookkeeping**, not a live query of all geofences actually held
by Play services.

The repository also records memo IDs before notification posting is attempted, so those
notifications can later be cancelled when their memos are completed or deleted. An ID can remain
recorded even when posting was unsuccessful. `ReminderPreferences` separately stores the user's
capacity-warning opt-out in SharedPreferences.

## 5. Google Play services receives the geofence

### `GeofenceGateway` and `ReminderRegion`

[`GeofenceGateway.kt`](app/src/main/java/com/sap/codelab/reminders/GeofenceGateway.kt) defines
the app-owned interface:

```text
add(regions)
remove(ids)
```

`ReminderRegion` is the app's representation of a geofence: ID, location, and radius.
The interface separates the manager from the concrete Google Play services API. Tests can use
a fake gateway rather than needing Play services.

### `PlayServicesGeofenceGateway`

[`PlayServicesGeofenceGateway.kt`](app/src/main/java/com/sap/codelab/reminders/PlayServicesGeofenceGateway.kt)
implements that interface.

For each region, it builds a Google Play services geofence with:

| Setting | Value |
|---|---|
| Request ID | Memo ID converted to a string |
| Shape | Circle centered on the memo location |
| Radius | Memo's radius in metres |
| Expiration | Never expires |
| Transition | `ENTER` |
| Initial trigger | `INITIAL_TRIGGER_ENTER` |

It then calls `client.addGeofences(...)`.

**`INITIAL_TRIGGER_ENTER` matters:** when a geofence is newly registered and the device is
already inside, Play services may report an initial entry. It does not mean that repeatedly
sending the same coordinate generates an entry every time.

The gateway supplies a `PendingIntent` targeting `GeofenceTransitionReceiver`. That is how
Play services can deliver an event to the app later, including while the UI is not open.

At this point, the app has asked Play services to monitor an area. There is still **no
notification scheduled for a particular clock time**.

## 6. The device enters the area

### `GeofenceTransitionReceiver`

[`GeofenceTransitionReceiver.kt`](app/src/main/java/com/sap/codelab/reminders/GeofenceTransitionReceiver.kt)
receives the broadcast from Play services.

For a geofence event, it:

1. Parses the `GeofencingEvent`.
2. Logs and handles an event error if one is present.
3. Ignores transitions other than `ENTER`.
4. Converts the triggering geofences' request IDs back into memo IDs.
5. Removes duplicate IDs within that event.
6. Enqueues `ReminderReconcileWorker` with those IDs in `entered`.

The receiver does **not** build the notification itself. It passes the event to WorkManager.

It uses `goAsync()` and a coroutine per event to wait for the work request to be persisted before finishing the
broadcast. The wait has an eight-second timeout; enqueue failures and timeouts are logged.

The same receiver also handles certain system events:

- Boot completed, after the device is unlocked.
- App package replaced.
- Location providers changed.

For these, it requests a **forced reconciliation** rather than treating the event as a memo entry.
A geofence-provider "not available" error also causes a forced reconciliation request.

Because forced reconciliation re-registers geofences, and registration uses
`INITIAL_TRIGGER_ENTER`, registration itself can lead to another entry event if the device is
already inside.

### After a device reboot

The manifest declares `RECEIVE_BOOT_COMPLETED` and registers the receiver for
`BOOT_COMPLETED`. Android can start the app's process in the background to deliver that
broadcast; the user does not need to open a screen. The receiver enqueues forced reconciliation,
which reads the saved memos and asks Play services to register the eligible geofences again.

This is the intended **post-unlock** path: the receiver does not declare Direct Boot support, so
reminders should not be assumed to work before the first unlock after a reboot. Permissions,
enabled location and notifications, and working Play services are still required. WorkManager
and Play services may take time to complete registration and detect transitions. If the app is
force-stopped in system settings, Android normally prevents its broadcasts from being delivered
until the app is launched again.

A real reboot without opening the app has not yet been verified end-to-end.

## 7. The worker processes the entry and posts a notification

The worker calls `GeolocationNotificationManager.reconcile()` again, now with `enteredIds`.

For each distinct ID, the manager:

1. Checks the current reminder capabilities.
2. Reads the memo from the repository again.
3. Checks that the memo is still eligible.
4. Records its ID in the posted-notification bookkeeping.
5. Calls `notifications.post(memo)`.
6. If posting succeeds and `notifiedAt` is still null, records the first delivery timestamp.

Reading the memo again is important: the memo might have been completed or deleted between the
Play services event and the worker running. In that case, it should no longer be notified.

If a required capability is missing when the worker processes the entry, this code **does not
post that event**. It then reconciles registrations according to the current capability state.

### `MemoNotificationPublisher`

[`MemoNotificationPublisher.kt`](app/src/main/java/com/sap/codelab/reminders/MemoNotificationPublisher.kt)
interacts with Android's `NotificationManager`.

It creates a notification channel called `memo_arrivals`, then, for a post:

- Uses the memo title as the notification title.
- Uses the first **140 Unicode code points** of the description as the text.
- Uses the location notification icon.
- Creates an intent to open `ViewMemo` for that memo.
- Uses `TaskStackBuilder` to provide a Home parent stack.
- Calls `NotificationManager.notify(...)`.

The notification identity uses the memo ID as a string tag. Therefore, posting another
notification for the same memo **updates/replaces the existing notification**, rather than
creating a separate notification for every entry.

The repeat-reminder change removed `setOnlyAlertOnce(true)`. As a result, updating the
still-visible notification is allowed to alert again, subject to Android's notification settings
and behavior.

Tapping the notification opens the memo details and automatically dismisses that notification.

## 8. What changed from once to repeat

Previously, the sequence was:

```text
entry -> notification posted -> notifiedAt set
                             -> memo no longer eligible
                             -> geofence removed
```

Now it is:

```text
entry -> notification posted -> first notifiedAt retained
                             -> memo stays eligible
                             -> geofence stays registered
```

On a later detected entry, the manager can post again even though `notifiedAt` is already set.

`notifiedAt` remains in the database for compatibility and records the **first** successful post;
it is not updated on every entry and no longer means "stop reminding."

The details screen also no longer displays "Arrival reminder already delivered" as a terminal
status.

**Repeat does not mean continuous notifications while you remain inside.** Normally, Play
services needs to detect the device leaving and then entering again. Re-registration with an
initial trigger is a separate case that can also produce an entry.

## 9. Completing or deleting a memo

### Completion

On Home, checking a memo causes
[`HomeViewModel.kt`](app/src/main/java/com/sap/codelab/view/home/HomeViewModel.kt) to call
`Repository.setCompleted(id, true)`.

The repository updates the database, and the observer requests reconciliation. During reconciliation:

- The completed memo is no longer eligible.
- Its known geofence is removed.
- Its posted notification is cancelled.
- If another eligible memo was waiting beyond the 100 limit, it can take the freed slot.

In Home's Show All view, unchecking a completed memo reopens it. This preserves its existing
`notifiedAt` value and requests reconciliation, making its reminder eligible for registration
again. If the device is already inside, registration's initial-entry trigger may notify again.

### Deletion

Deleting a memo from
[`ViewMemo.kt`](app/src/main/java/com/sap/codelab/view/detail/ViewMemo.kt) follows the same
general pattern:

```text
delete database row -> observer enqueues reconciliation
                    -> remove known geofence
                    -> cancel posted notification
```

These are background operations, so cleanup is not necessarily instantaneous.

## 10. What to expect in the emulator

For the example coordinates:

```bash
# Move outside the reminder area
adb emu geo fix 13.45000 52.52159

# Then move to the memo's location
adb emu geo fix 13.41385 52.52159
```

Remember: `adb emu geo fix` takes **longitude first**, while the app displays **latitude first**.

For a useful repeat test:

1. Install and launch the build containing the repeat-reminder change.
2. Ensure the memo is open, not completed, and that precise location, background location,
   device location, and notifications are enabled.
3. Move sufficiently outside the saved radius and allow the emulator and Play services time to
   register the change.
4. Move inside and wait for the notification.
5. Move outside again, wait, then return inside.

Geofence delivery is controlled by Play services and Android; it can be delayed, especially in
the background. Repeatedly setting the same coordinate does not guarantee repeated events.

During a manual debugger session, an entry reported as a **re-entry after an earlier
notification** reached `GeofenceTransitionReceiver`, passed the eligibility check, and reached
`MemoNotificationPublisher`. Android showed the notification. This confirms that repeat path
worked for that attempt, but does not explain why an earlier attempt did not notify or guarantee
timely delivery for every transition.

To test reboot recovery without opening the app:

1. Move outside the saved reminder radius.
2. Run `adb reboot`, then `adb wait-for-device`.
3. Wait for Android to finish booting and unlock the emulator, but do not launch the app.
4. Allow time for re-registration, then move inside and wait for the notification.

The example outside coordinate above is well outside the allowed radius for that example memo;
choose an appropriate outside point for a different memo. A notification after this procedure
would verify the path for that particular emulator run, not prove that delivery is immediate or
guaranteed in all conditions.

To inspect this app's reminder debug messages and errors:

```bash
adb logcat -s MemoReminders:D '*:S'
```

In the current working tree, the worker logs its `force` and `entered` inputs, and the manager
logs the regions it intends to add before calling Play services. An additions log is **not**
confirmation that registration succeeded. These debug logs may include memo IDs and reminder
coordinates. For errors only:

```bash
adb logcat -s MemoReminders:E
```

An empty error log does **not** prove registration or delivery succeeded. The app does not log
every successful registration or transition.
