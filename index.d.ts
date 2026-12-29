// Type definitions for @thekingzoom/react-native-background-geolocation
// Project: https://github.com/rvgroup/react-native-background-geolocation

export type Event =
  | 'location'
  | 'stationary'
  | 'activity'
  | 'start'
  | 'stop'
  | 'error'
  | 'authorization'
  | 'foreground'
  | 'background'
  | 'abort_requested'
  | 'http_authorization';

export type HeadlessTaskEventName = 'location' | 'stationary' | 'activity';
export type iOSActivityType = 'AutomotiveNavigation' | 'OtherNavigation' | 'Fitness' | 'Other';
export type NativeProvider = 'gps' | 'network' | 'passive' | 'fused';
export type ActivityType =
  | 'IN_VEHICLE'
  | 'ON_BICYCLE'
  | 'ON_FOOT'
  | 'RUNNING'
  | 'STILL'
  | 'TILTING'
  | 'UNKNOWN'
  | 'WALKING';
export type LogLevel = 'TRACE' | 'DEBUG' | 'INFO' | 'WARN' | 'ERROR';
export type LocationProvider = 0 | 1 | 2;
export type AuthorizationStatus = 0 | 1 | 2;
export type AccuracyLevel = 0 | 100 | 1000 | 10000 | number;
export type LocationErrorCode = 1 | 2 | 3;
export type ServiceMode = 0 | 1;

export interface ConfigureOptions {
  /**
   * Set location provider.
   *
   * Platform: all
   * Available providers:
   *  DISTANCE_FILTER_PROVIDER,
   *  ACTIVITY_PROVIDER
   *  RAW_PROVIDER
   *
   * @default DISTANCE_FILTER_PROVIDER
   */
  locationProvider?: LocationProvider;

  /**
   * Desired accuracy in meters.
   *
   * Note: Accuracy has a direct effect on power drain. Lower accuracy means a
   * lower power drain.
   *
   * @default MEDIUM_ACCURACY
   */
  desiredAccuracy?: AccuracyLevel;

  /**
   * Stationary radius in meters.
   *
   * When stopped, the minimum distance the device must move beyond the
   * stationary location for aggressive background tracking to engage.
   *
   * Platform: all
   * Provider: DISTANCE_FILTER
   *
   * @default 50
   */
  stationaryRadius?: number;

  /**
   * Emit sounds for the plugin life-cycle events (debugging).
   *
   * @default false
   */
  debug?: boolean;

  /**
   * The minimum distance (in meters) a device must move horizontally before
   * an update event is generated.
   *
   * Platform: all
   * Provider: DISTANCE_FILTER, RAW
   *
   * @default 500
   */
  distanceFilter?: number;

  /**
   * Force a stop when the application is terminated.
   *
   * @default true
   */
  stopOnTerminate?: boolean;

  /**
   * Start the background service on device boot.
   *
   * Platform: Android
   *
   * @default false
   */
  startOnBoot?: boolean;

  /**
   * The minimum time interval between location updates in milliseconds.
   *
   * Platform: Android
   *
   * @default 60000
   */
  interval?: number;

  /**
   * Fastest rate in milliseconds at which the app can handle location updates.
   *
   * Platform: Android
   * Provider: ACTIVITY
   *
   * @default 120000
   */
  fastestInterval?: number;

  /**
   * Rate in milliseconds at which activity recognition occurs.
   *
   * Platform: Android
   * Provider: ACTIVITY
   *
   * @default 10000
   */
  activitiesInterval?: number;

  /**
   * @deprecated Stop location updates when the STILL activity is detected.
   */
  stopOnStillActivity?: boolean;

  /**
   * Enable local notifications when tracking and syncing locations.
   *
   * Platform: Android
   *
   * @default true
   */
  notificationsEnabled?: boolean;

  /**
   * Allow the location service to run in the foreground.
   * A foreground service requires a visible notification.
   *
   * Platform: Android
   *
   * @default false
   */
  startForeground?: boolean;

  /**
   * Custom notification title.
   *
   * Platform: Android
   *
   * @default "Background tracking"
   */
  notificationTitle?: string | null;

  /**
   * Custom notification text.
   *
   * Platform: Android
   *
   * @default "ENABLED"
   */
  notificationText?: string | null;

  /**
   * The accent color (hex triplet) to use for the notification, e.g. #4CAF50.
   *
   * Platform: Android
   */
  notificationIconColor?: string | null;

  /**
   * The filename of a custom large notification icon.
   *
   * Platform: Android
   */
  notificationIconLarge?: string | null;

  /**
   * The filename of a custom small notification icon.
   *
   * Platform: Android
   */
  notificationIconSmall?: string | null;

  /**
   * Activity type. Affects the iOS GPS algorithm.
   *
   * Platform: iOS
   *
   * @default "OtherNavigation"
   */
  activityType?: iOSActivityType;

  /**
   * Pause location updates when the app is paused.
   *
   * Platform: iOS
   *
   * @default false
   */
  pauseLocationUpdates?: boolean;

  /**
   * Switch to less accurate significant changes and region monitoring when in
   * the background.
   *
   * Platform: iOS
   *
   * @default false
   */
  saveBatteryOnBackground?: boolean;

  /**
   * Server URL where recorded locations are posted.
   *
   * Platform: all
   */
  url?: string | null;

  /**
   * Server URL where failed locations are synced.
   *
   * Platform: all
   */
  syncUrl?: string | null;

  /**
   * How many previously failed locations are sent to the server at once.
   *
   * @default 100
   */
  syncThreshold?: number;

  /**
   * Optional HTTP headers sent with every request.
   */
  httpHeaders?: Record<string, string>;

  /**
   * Limit the maximum number of locations stored in the database.
   *
   * @default 10000
   */
  maxLocations?: number;

  /**
   * Custom HTTP post template.
   */
  postTemplate?: Record<string, unknown> | unknown[];
}

export interface LocationOptions {
  /** Maximum time in milliseconds the device will wait for a location. */
  timeout?: number;

  /** Maximum age in milliseconds of a cached location that is acceptable. */
  maximumAge?: number;

  /** Request a more accurate position when the device supports it. */
  enableHighAccuracy?: boolean;
}

export interface Location {
  /** ID of the location as stored in the database, when available. */
  id?: number;

  /** Native provider responsible for the location. */
  provider: NativeProvider;

  /** Configured location provider. */
  locationProvider: number;

  /** UTC time of this fix, in milliseconds since January 1, 1970. */
  time: number;

  /** Latitude, in degrees. */
  latitude: number;

  /** Longitude, in degrees. */
  longitude: number;

  /** Estimated accuracy of this location, in meters. */
  accuracy: number;

  /** Speed in meters/second over ground, when available. */
  speed?: number;

  /** Altitude in meters above the WGS 84 reference ellipsoid, when available. */
  altitude?: number;

  /** Bearing in degrees, when available. */
  bearing?: number;

  /** @deprecated Alias for bearing emitted on iOS. */
  heading?: number;

  /** Stationary region radius, when reported. */
  radius?: number;

  /** Monotonic timestamp of the fix, in nanoseconds. (Android only) */
  elapsedRealtimeNanos?: number;

  /** True if the location was recorded by a mock provider. (Android only) */
  isFromMockProvider?: boolean;

  /** True if the device has mock locations enabled. (Android only) */
  mockLocationsEnabled?: boolean;
}

export interface StationaryLocation extends Location {
  radius: number;
}

export interface LocationError {
  /**
   * Reason for the error.
   *
   * Possible error codes:
   *  1. PERMISSION_DENIED
   *  2. LOCATION_UNAVAILABLE
   *  3. TIMEOUT
   */
  code: LocationErrorCode;

  /** Message describing the details of the error. */
  message: string;
}

export interface BackgroundGeolocationError {
  code: number;
  message: string;
  cause?: {
    message?: string;
  };
}

export interface Activity {
  /** Percentage indicating the likelihood the user is performing this activity. */
  confidence: number;

  /** Type of the activity. */
  type: ActivityType;
}

export interface ServiceStatus {
  /** True if the service is running. */
  isRunning: boolean;

  /** True if location services are enabled. */
  locationServicesEnabled: boolean;

  /** @deprecated Use locationServicesEnabled. */
  hasPermissions?: boolean;

  /**
   * Authorization status.
   *
   * Possible values:
   *  NOT_AUTHORIZED, AUTHORIZED, AUTHORIZED_FOREGROUND
   */
  authorization: AuthorizationStatus;
}

export interface LogEntry {
  /** ID of the log entry as stored in the database. */
  id: number;

  /** Timestamp in milliseconds since the beginning of the UNIX epoch. */
  timestamp: number | string;

  /** Log level. */
  level: LogLevel;

  /** Log message. */
  message: string;

  /** Recorded stack trace. (Android only, on iOS part of the message) */
  stackTrace?: string;

  /** Android log context. */
  context?: number;

  /** Logger name. */
  logger?: string;
}

export interface EventSubscription {
  remove(): void;
}

export interface HeadlessTaskEvent {
  /** Name of the event: "location", "stationary" or "activity". */
  name: HeadlessTaskEventName;

  /** Event parameters. */
  params: Location | StationaryLocation | Activity;
}

export interface BackgroundGeolocationPlugin {
  DISTANCE_FILTER_PROVIDER: LocationProvider;
  ACTIVITY_PROVIDER: LocationProvider;
  RAW_PROVIDER: LocationProvider;

  BACKGROUND_MODE: ServiceMode;
  FOREGROUND_MODE: ServiceMode;

  NOT_AUTHORIZED: AuthorizationStatus;
  AUTHORIZED: AuthorizationStatus;
  AUTHORIZED_FOREGROUND: AuthorizationStatus;

  HIGH_ACCURACY: AccuracyLevel;
  MEDIUM_ACCURACY: AccuracyLevel;
  LOW_ACCURACY: AccuracyLevel;
  PASSIVE_ACCURACY: AccuracyLevel;

  LOG_ERROR: LogLevel;
  LOG_WARN: LogLevel;
  LOG_INFO: LogLevel;
  LOG_DEBUG: LogLevel;
  LOG_TRACE: LogLevel;

  PERMISSION_DENIED: LocationErrorCode;
  LOCATION_UNAVAILABLE: LocationErrorCode;
  TIMEOUT: LocationErrorCode;

  events: readonly Event[];

  // ---------------------------------------------------------------------------
  // Promise based API
  // ---------------------------------------------------------------------------

  /** Configure the plugin. */
  configureAsync(options: ConfigureOptions): Promise<void>;

  /**
   * Start tracking and resolve when the native service reports that it is
   * running. Rejects when the service cannot start (for example, when the
   * user denies location permission).
   */
  startAsync(options?: { timeout?: number }): Promise<ServiceStatus>;

  /** Stop tracking and resolve when the native service has stopped. */
  stopAsync(options?: { timeout?: number }): Promise<void>;

  /** Read the current service status. */
  checkStatusAsync(): Promise<ServiceStatus>;

  /** Request a single location fix. */
  getCurrentLocationAsync(options?: LocationOptions): Promise<Location>;

  /** Return the current stationary location, or null when unavailable. */
  getStationaryLocationAsync(): Promise<StationaryLocation | null>;

  /** Return all stored locations. */
  getLocationsAsync(): Promise<Location[]>;

  /** Return locations which have not been posted to the server yet. */
  getValidLocationsAsync(): Promise<Location[]>;

  /** Delete a location by ID. */
  deleteLocationAsync(locationId: number): Promise<void>;

  /** Delete all stored locations. */
  deleteAllLocationsAsync(): Promise<void>;

  /** Switch the operation mode. (iOS only) */
  switchModeAsync(modeId: ServiceMode): Promise<void>;

  /** Return the stored configuration. */
  getConfigAsync(): Promise<ConfigureOptions>;

  /** Return logged events. */
  getLogEntriesAsync(limit: number, offset?: number, minLevel?: LogLevel): Promise<LogEntry[]>;

  /** Force sync of pending locations, ignoring syncThreshold. */
  forceSyncAsync(): Promise<void>;

  /**
   * Request the Android 10+ activity recognition permission. Optional: when
   * denied, activity updates are disabled but location tracking keeps working.
   */
  requestActivityRecognitionPermissionAsync(): Promise<void>;

  requestActivityRecognitionPermission(
    success?: () => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  /** Begin a background task. Resolves with -1 on Android. (iOS only) */
  startTaskAsync(): Promise<number>;

  /** End a background task. (iOS only) */
  endTaskAsync(taskKey: number): Promise<void>;

  // ---------------------------------------------------------------------------
  // Legacy callback API
  // ---------------------------------------------------------------------------

  configure(options: ConfigureOptions): Promise<void>;
  configure(options: ConfigureOptions, success?: () => void, fail?: (error: BackgroundGeolocationError) => void): void;

  /** Start background geolocation. */
  start(): void;

  /** Stop background geolocation. */
  stop(): void;

  checkStatus(): Promise<ServiceStatus>;
  checkStatus(
    success: (status: ServiceStatus) => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  /** Show app settings so the user can change location permissions. */
  showAppSettings(): void;

  /** Show system location settings. (Android only) */
  showLocationSettings(): void;

  getStationaryLocation(): Promise<StationaryLocation | null>;
  getStationaryLocation(
    success: (location: StationaryLocation | null) => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  getCurrentLocation(options?: LocationOptions): Promise<Location>;
  getCurrentLocation(
    success: (location: Location) => void,
    fail?: (error: LocationError) => void,
    options?: LocationOptions,
  ): void;

  getLocations(): Promise<Location[]>;
  getLocations(
    success: (locations: Location[]) => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  getValidLocations(): Promise<Location[]>;
  getValidLocations(
    success: (locations: Location[]) => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  deleteLocation(locationId: number): Promise<void>;
  deleteLocation(
    locationId: number,
    success?: () => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  deleteAllLocations(): Promise<void>;
  deleteAllLocations(
    success?: () => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  switchMode(modeId: ServiceMode): Promise<void>;
  switchMode(
    modeId: ServiceMode,
    success?: () => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  getConfig(): Promise<ConfigureOptions>;
  getConfig(
    success: (options: ConfigureOptions) => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  getLogEntries(limit: number, offset?: number, minLevel?: LogLevel): Promise<LogEntry[]>;
  /** @deprecated Use the (limit, offset, minLevel, success, fail) signature. */
  getLogEntries(
    limit: number,
    success: (entries: LogEntry[]) => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;
  getLogEntries(
    limit: number,
    offset: number,
    minLevel: LogLevel,
    success: (entries: LogEntry[]) => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  forceSync(): Promise<void>;
  forceSync(
    success?: () => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  startTask(
    success: (taskKey: number) => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  endTask(
    taskKey: number,
    success?: () => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  /**
   * Register a headless task that runs when the app process has been killed
   * but tracking continues.
   */
  headlessTask(
    task: (event: HeadlessTaskEvent) => void,
    success?: () => void,
    fail?: (error: BackgroundGeolocationError) => void,
  ): void;

  /** Subscribe to a geolocation event. */
  on(eventName: 'location', callback: (location: Location) => void): EventSubscription;
  on(eventName: 'stationary', callback: (location: StationaryLocation) => void): EventSubscription;
  on(eventName: 'activity', callback: (activity: Activity) => void): EventSubscription;
  on(eventName: 'start', callback: () => void): EventSubscription;
  on(eventName: 'stop', callback: () => void): EventSubscription;
  on(eventName: 'error', callback: (error: BackgroundGeolocationError) => void): EventSubscription;
  on(eventName: 'authorization', callback: (status: AuthorizationStatus) => void): EventSubscription;
  on(eventName: 'foreground', callback: () => void): EventSubscription;
  on(eventName: 'background', callback: () => void): EventSubscription;
  on(eventName: 'abort_requested', callback: () => void): EventSubscription;
  on(eventName: 'http_authorization', callback: () => void): EventSubscription;

  /** Subscribe to the next occurrence of an event. */
  once(eventName: Event, callback: (...args: unknown[]) => void): EventSubscription;

  /** Remove a specific listener, or all listeners of an event. */
  off(eventName?: Event, callback?: (...args: unknown[]) => void): void;

  /** Remove all listeners of an event (or of every event). */
  removeAllListeners(event?: Event): void;
}

declare const BackgroundGeolocation: BackgroundGeolocationPlugin;

export default BackgroundGeolocation;
