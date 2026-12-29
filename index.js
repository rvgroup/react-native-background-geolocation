'use strict';

/**
 * React Native Background Geolocation
 *
 * The module keeps the legacy callback API for backwards compatibility and
 * adds a promise based API (`*Async` methods) plus typed event subscriptions.
 */

const {
  AppRegistry,
  DeviceEventEmitter,
  NativeEventEmitter,
  NativeModules,
  Platform,
} = require('react-native');

const TAG = 'RNBackgroundGeolocation';
const TASK_KEY = 'com.marianhello.bgloc.react.headless.Task';

const nativeModule = NativeModules.BackgroundGeolocation;

const EVENTS = [
  'location',
  'stationary',
  'activity',
  'start',
  'stop',
  'error',
  'authorization',
  'foreground',
  'background',
  'abort_requested',
  'http_authorization',
];

const DISTANCE_FILTER_PROVIDER = 0;
const ACTIVITY_PROVIDER = 1;
const RAW_PROVIDER = 2;

const BACKGROUND_MODE = 0;
const FOREGROUND_MODE = 1;

const NOT_AUTHORIZED = 0;
const AUTHORIZED = 1;
const AUTHORIZED_FOREGROUND = 2;

const HIGH_ACCURACY = 0;
const MEDIUM_ACCURACY = 100;
const LOW_ACCURACY = 1000;
const PASSIVE_ACCURACY = 10000;

const LOG_ERROR = 'ERROR';
const LOG_WARN = 'WARN';
const LOG_INFO = 'INFO';
const LOG_DEBUG = 'DEBUG';
const LOG_TRACE = 'TRACE';

const PERMISSION_DENIED = 1;
const LOCATION_UNAVAILABLE = 2;
const TIMEOUT = 3;

/**
 * NativeEventEmitter is preferred because it tells the native module when
 * listeners are attached/detached. Fall back to the global emitter for older
 * native implementations that do not expose addListener/removeListeners.
 */
function createEventEmitter() {
  if (!nativeModule) {
    return DeviceEventEmitter;
  }

  const hasListenerContract =
    typeof nativeModule.addListener === 'function' &&
    typeof nativeModule.removeListeners === 'function';

  // NativeEventEmitter requires a non-null module on iOS, but it also works
  // with a module that does not implement the listener contract (with a
  // warning). Only use it when the contract is present.
  if (Platform.OS === 'ios' || hasListenerContract) {
    try {
      return new NativeEventEmitter(nativeModule);
    } catch (error) {
      console.warn(`${TAG}: falling back to DeviceEventEmitter`, error);
    }
  }

  return DeviceEventEmitter;
}

const emitter = createEventEmitter();

function emptyFn() {}

function defaultErrorHandler(error) {
  const cause = error && error.cause;
  const causeMessage = cause && cause.message;
  const message = error && error.message ? error.message : String(error);

  // Never throw from a native callback: it would become an unhandled JS error
  // that is very hard to trace back to geolocation.
  console.warn(`${TAG}: ${message}${causeMessage ? `: ${causeMessage}` : ''}`);
}

function assertListener(callbackFn) {
  if (typeof callbackFn !== 'function') {
    throw new TypeError(`${TAG}: callback function must be provided`);
  }
}

function assertEvent(event) {
  if (EVENTS.indexOf(event) < 0) {
    throw new Error(`${TAG}: Unknown event "${event}"`);
  }
}

function assertNativeModule() {
  if (!nativeModule) {
    throw new Error(
      `${TAG}: native module is not linked. Rebuild the application after ` +
        'installing the package (Android: assemble; iOS: pod install).',
    );
  }
}

/**
 * Invoke a native method that reports through success/error callbacks and
 * convert it to a promise.
 *
 * @param {string} method
 * @param {Array} args Arguments placed before the two callbacks.
 * @returns {Promise<any>}
 */
function callNative(method, args) {
  return new Promise((resolve, reject) => {
    if (!nativeModule || typeof nativeModule[method] !== 'function') {
      reject(new Error(`${TAG}: "${method}" is not available on this platform`));
      return;
    }

    try {
      nativeModule[method].apply(nativeModule, (args || []).concat([resolve, reject]));
    } catch (error) {
      reject(error);
    }
  });
}

function addListener(event, callbackFn) {
  assertEvent(event);
  assertListener(callbackFn);
  return emitter.addListener(event, callbackFn);
}

/**
 * Wait for a service lifecycle event, with a timeout and error propagation.
 *
 * @param {string} event
 * @param {Function} action
 * @param {number} timeoutMs
 * @returns {Promise<void>}
 */
function waitForEvent(event, action, timeoutMs, extraSubscriptions) {
  return new Promise((resolve, reject) => {
    let settled = false;
    let timer = null;
    const subscriptions = [];

    const cleanup = () => {
      if (timer !== null) {
        clearTimeout(timer);
        timer = null;
      }
      subscriptions.forEach(subscription => subscription.remove());
      subscriptions.length = 0;
    };

    const finish = (error, value) => {
      if (settled) {
        return;
      }
      settled = true;
      cleanup();
      if (error) {
        reject(error);
      } else {
        resolve(value);
      }
    };

    subscriptions.push(
      addListener(event, value => finish(null, value)),
      addListener('error', error => finish(error)),
    );

    if (typeof extraSubscriptions === 'function') {
      const extra = extraSubscriptions(finish);
      if (Array.isArray(extra)) {
        extra.forEach(subscription => subscriptions.push(subscription));
      }
    }

    if (timeoutMs > 0) {
      timer = setTimeout(
        () => finish(new Error(`${TAG}: timed out waiting for "${event}" event`)),
        timeoutMs,
      );
    }

    try {
      action();
    } catch (error) {
      finish(error);
    }
  });
}

async function checkStatusAsync() {
  return callNative('checkStatus', []);
}

async function configureAsync(options) {
  if (!options || typeof options !== 'object') {
    throw new TypeError(`${TAG}: configure options must be an object`);
  }
  await callNative('configure', [options]);
}

async function getCurrentLocationAsync(options) {
  const normalized = Object.assign(
    { timeout: 30000, maximumAge: 0, enableHighAccuracy: true },
    options || {},
  );
  return callNative('getCurrentLocation', [normalized]);
}

async function getStationaryLocationAsync() {
  const location = await callNative('getStationaryLocation', []);
  return location === undefined ? null : location;
}

async function getLocationsAsync() {
  return callNative('getLocations', []);
}

async function getValidLocationsAsync() {
  return callNative('getValidLocations', []);
}

async function deleteLocationAsync(locationId) {
  if (typeof locationId !== 'number') {
    throw new TypeError(`${TAG}: locationId must be a number`);
  }
  await callNative('deleteLocation', [locationId]);
}

async function deleteAllLocationsAsync() {
  await callNative('deleteAllLocations', []);
}

async function switchModeAsync(modeId) {
  await callNative('switchMode', [modeId]);
}

async function getConfigAsync() {
  return callNative('getConfig', []);
}

async function getLogEntriesAsync(limit, offset, minLevel) {
  return callNative('getLogEntries', [
    limit,
    offset === undefined ? 0 : offset,
    minLevel === undefined ? LOG_DEBUG : minLevel,
  ]);
}

async function forceSyncAsync() {
  await callNative('forceSync', []);
}

async function requestActivityRecognitionPermissionAsync() {
  if (Platform.OS !== 'android') {
    return;
  }
  if (!nativeModule || typeof nativeModule.requestActivityRecognitionPermission !== 'function') {
    return;
  }
  await callNative('requestActivityRecognitionPermission', []);
}

/**
 * Start the service and resolve once the native "start" event is emitted.
 *
 * The check before starting makes repeated calls safe: if the service is
 * already running no event would be emitted, so the current status is returned.
 *
 * @param {{timeout?: number}} [options]
 * @returns {Promise<object>} The service status after start.
 */
async function startAsync(options) {
  const timeout = options && typeof options.timeout === 'number' ? options.timeout : 15000;
  const status = await checkStatusAsync();

  if (status && status.isRunning) {
    return status;
  }

  try {
    await waitForEvent(
      'start',
      () => nativeModule.start(),
      timeout,
      finish => [
        addListener('authorization', authStatus => {
          if (authStatus === NOT_AUTHORIZED) {
            const error = new Error(`${TAG}: location permission denied`);
            error.code = PERMISSION_DENIED;
            finish(error);
          }
        }),
      ],
    );
  } catch (error) {
    // The service may have started between the status check and the timeout.
    const currentStatus = await checkStatusAsync().catch(() => null);
    if (!currentStatus || !currentStatus.isRunning) {
      throw error;
    }
    return currentStatus;
  }

  return checkStatusAsync();
}

/**
 * Stop the service and resolve once the native "stop" event is emitted.
 *
 * @param {{timeout?: number}} [options]
 * @returns {Promise<void>}
 */
async function stopAsync(options) {
  const timeout = options && typeof options.timeout === 'number' ? options.timeout : 10000;
  const status = await checkStatusAsync();

  if (!status || !status.isRunning) {
    return;
  }

  try {
    await waitForEvent('stop', () => nativeModule.stop(), timeout);
  } catch (error) {
    const currentStatus = await checkStatusAsync().catch(() => null);
    if (currentStatus && currentStatus.isRunning) {
      throw error;
    }
  }
}

async function startTaskAsync() {
  if (!nativeModule || typeof nativeModule.startTask !== 'function') {
    // Android keeps the JS context alive while the app process lives.
    return -1;
  }
  return callNative('startTask', []);
}

async function endTaskAsync(taskKey) {
  if (!nativeModule || typeof nativeModule.endTask !== 'function') {
    return;
  }
  nativeModule.endTask(taskKey);
}

const BackgroundGeolocation = {
  events: Object.freeze(EVENTS.slice()),

  DISTANCE_FILTER_PROVIDER,
  ACTIVITY_PROVIDER,
  RAW_PROVIDER,

  BACKGROUND_MODE,
  FOREGROUND_MODE,

  NOT_AUTHORIZED,
  AUTHORIZED,
  AUTHORIZED_FOREGROUND,

  HIGH_ACCURACY,
  MEDIUM_ACCURACY,
  LOW_ACCURACY,
  PASSIVE_ACCURACY,

  LOG_ERROR,
  LOG_WARN,
  LOG_INFO,
  LOG_DEBUG,
  LOG_TRACE,

  PERMISSION_DENIED,
  LOCATION_UNAVAILABLE,
  TIMEOUT,

  // ---------------------------------------------------------------------------
  // Promise based API
  // ---------------------------------------------------------------------------

  configureAsync,
  startAsync,
  stopAsync,
  checkStatusAsync,
  getCurrentLocationAsync,
  getStationaryLocationAsync,
  getLocationsAsync,
  getValidLocationsAsync,
  deleteLocationAsync,
  deleteAllLocationsAsync,
  switchModeAsync,
  getConfigAsync,
  getLogEntriesAsync,
  forceSyncAsync,
  requestActivityRecognitionPermissionAsync,
  startTaskAsync,
  endTaskAsync,

  // ---------------------------------------------------------------------------
  // Legacy callback API (kept for backwards compatibility)
  // ---------------------------------------------------------------------------

  configure: function(options, successFn, errorFn) {
    if (typeof successFn !== 'function' && typeof errorFn !== 'function') {
      return configureAsync(options);
    }
    assertNativeModule();
    nativeModule.configure(options, successFn || emptyFn, errorFn || defaultErrorHandler);
  },

  start: function() {
    assertNativeModule();
    nativeModule.start();
  },

  stop: function() {
    assertNativeModule();
    nativeModule.stop();
  },

  checkStatus: function(successFn, errorFn) {
    if (typeof successFn !== 'function' && typeof errorFn !== 'function') {
      return checkStatusAsync();
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.checkStatus(successFn, errorFn);
  },

  showAppSettings: function() {
    assertNativeModule();
    nativeModule.showAppSettings();
  },

  showLocationSettings: function() {
    assertNativeModule();
    nativeModule.showLocationSettings();
  },

  /**
   * Returns the current stationary location, or null when unavailable.
   */
  getStationaryLocation: function(successFn, errorFn) {
    if (typeof successFn !== 'function' && typeof errorFn !== 'function') {
      return getStationaryLocationAsync();
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.getStationaryLocation(successFn, errorFn);
  },

  getCurrentLocation: function(successFn, errorFn, options) {
    if (typeof successFn !== 'function') {
      return getCurrentLocationAsync(successFn || {});
    }
    options = options || {};
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.getCurrentLocation(options, successFn, errorFn);
  },

  getLocations: function(successFn, errorFn) {
    if (typeof successFn !== 'function') {
      return getLocationsAsync();
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.getLocations(successFn, errorFn);
  },

  getValidLocations: function(successFn, errorFn) {
    if (typeof successFn !== 'function') {
      return getValidLocationsAsync();
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.getValidLocations(successFn, errorFn);
  },

  deleteLocation: function(locationId, successFn, errorFn) {
    if (typeof successFn !== 'function' && typeof errorFn !== 'function') {
      return deleteLocationAsync(locationId);
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.deleteLocation(locationId, successFn, errorFn);
  },

  deleteAllLocations: function(successFn, errorFn) {
    if (typeof successFn !== 'function') {
      return deleteAllLocationsAsync();
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.deleteAllLocations(successFn, errorFn);
  },

  switchMode: function(modeId, successFn, errorFn) {
    if (typeof successFn !== 'function' && typeof errorFn !== 'function') {
      return switchModeAsync(modeId);
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.switchMode(modeId, successFn, errorFn);
  },

  getConfig: function(successFn, errorFn) {
    if (typeof successFn !== 'function') {
      return getConfigAsync();
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.getConfig(successFn, errorFn);
  },

  getLogEntries: function(limit) {
    const args = Array.prototype.slice.call(arguments);
    let offset = 0;
    let minLevel = LOG_DEBUG;
    let successFn;
    let errorFn;

    if (args.length > 1 && typeof args[1] === 'function') {
      // Backwards compatible (limit, success, error) signature.
      successFn = args[1];
      errorFn = args[2];
    } else {
      offset = args.length > 1 && args[1] !== undefined ? args[1] : 0;
      minLevel = args.length > 2 && args[2] !== undefined ? args[2] : LOG_DEBUG;
      successFn = args[3];
      errorFn = args[4];
    }

    if (typeof successFn !== 'function') {
      return getLogEntriesAsync(limit, offset, minLevel);
    }

    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.getLogEntries(limit, offset, minLevel, successFn, errorFn);
  },

  startTask: function(callbackFn) {
    assertListener(callbackFn);
    if (nativeModule && typeof nativeModule.startTask === 'function') {
      nativeModule.startTask(callbackFn);
    } else {
      // Android does not need explicit background tasks.
      callbackFn(-1);
    }
  },

  endTask: function(taskKey) {
    if (nativeModule && typeof nativeModule.endTask === 'function') {
      nativeModule.endTask(taskKey);
    }
  },

  headlessTask: function(task, successFn, errorFn) {
    assertListener(task);
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    AppRegistry.registerHeadlessTask(TASK_KEY, () => task);
    nativeModule.registerHeadlessTask(successFn, errorFn);
  },

  forceSync: function(successFn, errorFn) {
    if (typeof successFn !== 'function') {
      return forceSyncAsync();
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.forceSync(successFn, errorFn);
  },

  /**
   * Request the Android 10+ activity recognition permission. Optional:
   * activity updates are disabled when it is denied, location tracking keeps
   * working.
   */
  requestActivityRecognitionPermission: function(successFn, errorFn) {
    if (typeof successFn !== 'function') {
      return requestActivityRecognitionPermissionAsync();
    }
    successFn = successFn || emptyFn;
    errorFn = errorFn || defaultErrorHandler;
    if (!nativeModule) {
      errorFn(new Error(`${TAG}: native module is not linked`));
      return;
    }
    nativeModule.requestActivityRecognitionPermission(successFn, errorFn);
  },

  // ---------------------------------------------------------------------------
  // Events
  // ---------------------------------------------------------------------------

  /**
   * Subscribe to a geolocation event.
   *
   * @param {string} event
   * @param {Function} callbackFn
   * @returns {{remove(): void}}
   */
  on: addListener,

  /**
   * Subscribe to the next occurrence of an event.
   *
   * @param {string} event
   * @param {Function} callbackFn
   * @returns {{remove(): void}}
   */
  once: function(event, callbackFn) {
    assertEvent(event);
    assertListener(callbackFn);

    let subscription = null;
    const remove = () => {
      if (subscription) {
        subscription.remove();
        subscription = null;
      }
    };

    subscription = emitter.addListener(event, function() {
      remove();
      return callbackFn.apply(null, arguments);
    });

    return { remove };
  },

  /**
   * Remove a specific listener or every listener of an event.
   */
  off: function(event, callbackFn) {
    if (!event) {
      this.removeAllListeners();
      return;
    }
    assertEvent(event);
    if (typeof callbackFn === 'function' && typeof emitter.removeListener === 'function') {
      emitter.removeListener(event, callbackFn);
      return;
    }
    emitter.removeAllListeners(event);
  },

  removeAllListeners: function(event) {
    if (!event) {
      EVENTS.forEach(eventName => emitter.removeAllListeners(eventName));
      return;
    }
    if (EVENTS.indexOf(event) < 0) {
      console.warn(`${TAG}: removeAllListeners for unknown event "${event}"`);
      return;
    }
    emitter.removeAllListeners(event);
  },
};

module.exports = BackgroundGeolocation;
