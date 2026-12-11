# Geolocation library — deep analysis and modernization (December 2026)

## 1. Scope and baseline

The package is a fork of `mauron85/react-native-background-geolocation` with a
React Native bridge (`android/lib`), a native implementation (`android/common`),
and an iOS implementation (`ios/common`). The consumer is a React Native 0.87.1
app on Android `targetSdk 36` / `compileSdk 37` and iOS 15.1+.

The Android service received reliability fixes in November 2026. The JavaScript
API and the iOS bridge had not been modernized and still targeted React Native
0.60-era APIs. This pass covered the whole stack:

- JavaScript API and TypeScript definitions;
- Android 13–16 permission / foreground-service behavior;
- deprecated Google Play Services and platform location APIs;
- iOS React Native 0.87 compatibility and iOS 14+ authorization callbacks;
- build, packaging, tests and the consumer integration.

## 2. Findings

### 2.1 JavaScript layer

| Severity | Finding | Impact |
| --- | --- | --- |
| High | `index.js` only exposed callbacks; all request/response methods required nested callbacks | Hard to use from modern async code; errors are easy to lose |
| High | The default error handler **threw a string** from a native callback | Produced unhandled JS errors without a useful stack |
| High | `index.d.ts` declared `on()` as returning `void`, while the runtime returned a subscription | Leaked listeners and broken TypeScript contracts |
| Medium | Events were consumed through `DeviceEventEmitter` directly | No listener lifecycle contract for `NativeEventEmitter` |
| Medium | `scripts/postlink.js` called `@react-native-community/cli` internals that no longer exist (`build/link/patches/...`) | Broken install hook on React Native CLI 20 |
| Medium | No JavaScript tests | Promise/event regressions were undetected |
| Low | `configure`, `getLocations`, `getConfig`, `forceSync` etc. had no promise form | Inconsistent API |

### 2.2 Android

| Severity | Finding | Impact |
| --- | --- | --- |
| High | `lib` manifest exported `LocationServiceImpl` | Any app could bind/start the service |
| High | `lib` manifest did not declare `foregroundServiceType` while `common` did; after merging it produced `location|location` | Fragile manifest state across standalone vs. consumed builds |
| High | `ACTIVITY_PROVIDER` used removed `GoogleApiClient` / `FusedLocationApi`, pinned to Play Services 17.0.0 (2018) | No maintenance, no modern Play Services behavior |
| High | Android 14+ can reject `startForeground(..., FOREGROUND_SERVICE_TYPE_LOCATION)` when the type/permission is missing, and Android 12+ can reject starts from the background | A rejection escaped as a crash or a silent dead service |
| Medium | `POST_NOTIFICATIONS` and `FOREGROUND_SERVICE_LOCATION` were not declared by the library itself | Host-specific permission setup was mandatory |
| Medium | Activity recognition did not request `ACTIVITY_RECOGNITION` on Android 10+ | Activity provider silently failed on modern devices |
| Medium | Notification channel/builder lacked `setOnlyAlertOnce`, silent behavior, and a stop action | Noisy or non-controllable foreground notification |
| Medium | `NetworkInfo.getActiveNetworkInfo()` is deprecated | Wrong connectivity result on modern Android |
| Medium | `LocationManager.requestSingleUpdate(Criteria, ...)` and a copied Chromium `ThreadUtils.java` | Deprecated API and unnecessary third-party code |
| Medium | `PendingIntent` alarms used `FLAG_MUTABLE` | Unnecessary mutability / attack surface |
| Medium | WorkManager 2.8.0, Play Services 17.0.0, core 1.9.0 | Old dependencies, missing fixes |
| Low | Provider receivers were registered as `RECEIVER_EXPORTED` | External apps could spoof internal alarm/activity broadcasts |
| Low | `getProbableActivity` had an always-true filter and reversed `DetectedActivity` constructor arguments | Wrong activity selection / always `IN_VEHICLE` fallback |
| Low | `gradlew` was committed with CRLF | Fails on Unix shells/CI |

### 2.3 iOS

| Severity | Finding | Impact |
| --- | --- | --- |
| High | `RCTEventDispatcher.h` was imported, but React Native 0.87 ships only `RCTEventDispatcherProtocol.h` | iOS build break |
| High | Native module used `bridge.eventDispatcher sendDeviceEventWithName:` instead of `RCTEventEmitter` | Deprecated event path, no listener lifecycle |
| High | `CLLocationManager.authorizationStatus` class method is deprecated on iOS 14+ | Authorization events could be missed |
| High | Only the deprecated `didChangeAuthorizationStatus:` delegate was implemented | No iOS 14+ authorization updates |
| Medium | Podspec required `React` and iOS 9.0 | Incompatible with modern React Native / App Store expectations |
| Medium | `UILocalNotification` and `registerUserNotificationSettings:` were used | Removed/deprecated APIs since iOS 10 |
| Medium | No privacy manifest | App Store submission warning / SDK compliance gap |
| Low | `openURL:` without options/completion was used | Deprecated API |

### 2.4 Consumer app (`dsc-mobile`)

| Severity | Finding | Impact |
| --- | --- | --- |
| Medium | `gps.js` registered 3 native listeners on every `init()` and removed only the token listener on `close()` | Duplicate listeners after remount / hot reload |
| Medium | No `error` / `authorization` handling | A permission revocation left stale watchers active |
| Low | `locationUpdateInterval` / `fastestLocationUpdateInterval` were dead config keys | Confusing configuration, silently ignored |
| Low | App manifest did not list `FOREGROUND_SERVICE_LOCATION` explicitly | Relied on library manifest merging |

## 3. Changes made

### 3.1 JavaScript SDK

- `index.js`
  - Promise API: `configureAsync`, `startAsync`, `stopAsync`,
    `checkStatusAsync`, `getCurrentLocationAsync`, `getStationaryLocationAsync`,
    `getLocationsAsync`, `getValidLocationsAsync`, `deleteLocationAsync`,
    `deleteAllLocationsAsync`, `switchModeAsync`, `getConfigAsync`,
    `getLogEntriesAsync`, `forceSyncAsync`,
    `requestActivityRecognitionPermissionAsync`, `startTaskAsync`,
    `endTaskAsync`.
  - `startAsync()` checks the current state first and waits for the native
    `start` event, so it works even if the service is already running.
  - `on()` now returns a real subscription; added `once()` and `off()`.
  - `NativeEventEmitter` with a `DeviceEventEmitter` fallback.
  - Default error handler logs instead of throwing.
  - Legacy callbacks remain; callback-less request methods return promises.
  - Clear error when the native module is not linked.
- `index.d.ts`: complete promise/callback overloads, correct `Location` optional
  fields (`id`, `speed`, `altitude`, `bearing`, `elapsedRealtimeNanos`),
  `EventSubscription` return type, `timestamp` string/number, exported event
  type, new activity permission method.
- `test/index.test.js`: 15 Node tests covering constants, promises, event
  lifecycle, start/stop and backward compatibility.
- Removed obsolete `scripts/postlink.js` / `postunlink.js` / CLI-internal
  patches and the `plist` dependency.
- `react-native.config.js`: only autolinking metadata remains.
- `package.json`: `0.7.0`, Node 18, React Native 0.72+, files allowlist,
  `test` script.

### 3.2 Android

- Manifest: foreground-service type, `FOREGROUND_SERVICE_LOCATION`,
  `POST_NOTIFICATIONS`, `ACTIVITY_RECOGNITION`; `LocationServiceImpl` is no
  longer exported; receiver intent filters cleaned up; duplicate service
  declarations removed from `lib`.
- `NotificationHelper`: AndroidX channel settings, silent/only-alert-once
  foreground notification, stop action, notification-permission check.
- `LocationServiceImpl`: modern network capabilities, main-thread handler
  instead of copied Chromium `ThreadUtils`, `RECEIVER_NOT_EXPORTED`,
  `STOP_FOREGROUND_REMOVE`, foreground-service exception fallback to
  WorkManager.
- `ActivityRecognitionLocationProvider`: rewritten on
  `FusedLocationProviderClient` + `ActivityRecognitionClient`,
  `LocationRequest.Builder`, immutable PendingIntent, permission handling, and
  fixed activity selection.
- `BackgroundGeolocationFacade`: `LocationManagerCompat.isLocationEnabled`,
  non-exported location-mode receiver.
- `LocationManager`: `LocationManagerCompat.getCurrentLocation` instead of
  `requestSingleUpdate`.
- `DistanceFilterLocationProvider` / `RawLocationProvider`: immutable alarm
  PendingIntents, provider fallback, `IllegalArgumentException` handling.
- `BackgroundLocation` / `LocationMapper`: Android 31 `Location.isMock()`,
  `elapsedRealtimeNanos` exposed to JS.
- `BackgroundGeolocationModule`: `addListener` / `removeListeners` contract for
  `NativeEventEmitter`; activity recognition permission method.
- Build: Java 17, Play Services 21.3.0, WorkManager 2.10.5, core 1.16.0,
  compileSdk warning suppression, LF `gradlew`, `.gitattributes`; a Gradle
  guard now rejects Play Services Location overrides below 21.0.0 with a clear
  message.
- Tests: activity-selection regression tests; location manager tests updated
  for the compat API; 26 tests pass.

### 3.3 iOS

- `RCTBackgroundGeolocation` now subclasses `RCTEventEmitter`, declares
  `supportedEvents`, uses `sendEventWithName:body:` and removes notification
  observers on `invalidate`/`dealloc`.
- `MAURLocationManager` and `MAURDistanceFilterLocationProvider` read
  `CLLocationManager.authorizationStatus` on iOS 14+ and implement
  `locationManagerDidChangeAuthorization:`.
- Removed `UILocalNotification` / `registerUserNotificationSettings:`; debug
  notifications use `UNUserNotificationCenter`.
- Modernized settings opening and notification presentation options.
- Podspec: iOS 15.1, `React-Core`, explicit frameworks, privacy resource
  bundle.
- Added `ios/PrivacyInfo.xcprivacy` (precise location, file timestamps,
  no tracking).

### 3.4 Consumer app

- `gps.js`: correct `interval` / `fastestInterval` keys; all native listeners
  are tracked and removed in `close()`; added `error` and `authorization`
  handlers, including stopping active watchers when permission is revoked.
- `android/build.gradle`: Play Services Location upgraded from 18.0.0 to
  21.3.0, required by the modern activity provider.
- `AndroidManifest.xml`: explicit `FOREGROUND_SERVICE_LOCATION`.
- GPS tests extended to cover listener cleanup and permission revocation
  (9 tests pass).

## 4. Verification performed

| Check | Result |
| --- | --- |
| `npm test` (library JS) | 15/15 passed |
| `:@thekingzoom_react-native-background-geolocation-common:testDebugUnitTest` | 26/26 passed |
| `:lib:assembleDebug` with React Native 0.87.1 | passed |
| Verification app `assembleDebug` + `assembleRelease` (R8, resource shrinking) | passed |
| Merged manifest inspection | `foregroundServiceType="location"`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE_LOCATION`, service not exported |
| iOS changed files syntax-checked against React Native 0.87.1 headers and iOS 15.1 SDK | passed |
| Consumer Android debug build (`dsc-mobile`, RN 0.87.1, targetSdk 36) with the updated library | passed |
| Consumer GPS Jest suite | 9/9 passed |

Not run here: physical-device GPS, Android reboot/process-death scenarios, iOS
device background tracking, App Store validation. Those require device/emulator
runs and should be part of the release checklist.

## 5. Compatibility and migration notes

- Public JS method names and event names are unchanged.
- `on()` already returned a subscription at runtime; the type now matches.
- `configure(options)` without callbacks now returns a promise.
- The default error handler no longer throws; it logs with `console.warn`.
- iOS minimum is 15.1 (matches React Native 0.87).
- Android consumers must include the `common` Gradle module in
  `settings.gradle`; the obsolete postlink hook has been removed.
- `ACCESS_BACKGROUND_LOCATION` remains an app responsibility.
- `ACTIVITY_PROVIDER` users should request
  `requestActivityRecognitionPermissionAsync()` on Android 10+.

## 6. Recommended next increments

1. Add a TurboModule/codegen spec for the New Architecture. The current legacy
   module works through interop, but codegen removes the bridge interop layer.
2. Add a WorkManager watchdog so a killed foreground service is restarted
   without running a parallel one-minute location request while it is healthy.
3. Add instrumentation tests for FGS start/rejection, notification actions,
   reboot and Doze on Android 14–16.
4. Run iOS background/termination scenarios on a device and validate the
   privacy manifest with App Store tooling.
5. Consider moving the two Gradle modules into a single module to remove the
   manual `settings.gradle` step.
