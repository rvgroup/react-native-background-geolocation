'use strict';

const { test, beforeEach } = require('node:test');
const assert = require('node:assert');
const Module = require('node:module');

const listeners = new Map();
let nativeCalls = [];
let nativeOverrides = {};

function emit(event, value) {
  const handlers = listeners.get(event);
  if (!handlers) return;
  handlers.slice().forEach(handler => handler(value));
}

function addListener(event, handler) {
  if (!listeners.has(event)) listeners.set(event, []);
  const handlers = listeners.get(event);
  handlers.push(handler);
  return {
    remove() {
      const index = handlers.indexOf(handler);
      if (index >= 0) handlers.splice(index, 1);
    },
  };
}

function removeAllListeners(event) {
  if (event === undefined) listeners.clear();
  else listeners.delete(event);
}

function removeListener(event, handler) {
  const handlers = listeners.get(event);
  if (!handlers) return;
  const index = handlers.indexOf(handler);
  if (index >= 0) handlers.splice(index, 1);
}

class NativeEventEmitter {
  addListener(event, handler) {
    return addListener(event, handler);
  }
  removeAllListeners(event) {
    removeAllListeners(event);
  }
  removeListener(event, handler) {
    removeListener(event, handler);
  }
}

const nativeModule = new Proxy(
  {
    addListener() {},
    removeListeners() {},
  },
  {
    get(target, property) {
      if (property in nativeOverrides) return nativeOverrides[property];
      if (property in target) return target[property];
      if (typeof property !== 'string') return undefined;
      return (...args) => {
        nativeCalls.push([property, args]);
        const success = args[args.length - 2];
        const error = args[args.length - 1];
        const handler = nativeOverrides[`${property}:impl`];
        if (handler) return handler(success, error, ...args);
        if (typeof success === 'function') success(true);
      };
    },
  },
);

nativeOverrides['checkStatus:impl'] = success => success({ isRunning: false });

const originalLoad = Module._load;
Module._load = function(request, parent, isMain) {
  if (request === 'react-native') {
    return {
      AppRegistry: { registerHeadlessTask() {} },
      DeviceEventEmitter: {
        addListener,
        removeAllListeners,
        removeListener,
      },
      NativeEventEmitter,
      NativeModules: { BackgroundGeolocation: nativeModule },
      Platform: { OS: 'android' },
    };
  }
  return originalLoad.call(this, request, parent, isMain);
};

const BackgroundGeolocation = require('../index.js');

beforeEach(() => {
  listeners.clear();
  nativeCalls = [];
  nativeOverrides = {
    'checkStatus:impl': success => success({ isRunning: false }),
  };
});

test('exports stable constants and a frozen event list', () => {
  assert.strictEqual(BackgroundGeolocation.DISTANCE_FILTER_PROVIDER, 0);
  assert.strictEqual(BackgroundGeolocation.ACTIVITY_PROVIDER, 1);
  assert.strictEqual(BackgroundGeolocation.RAW_PROVIDER, 2);
  assert.strictEqual(BackgroundGeolocation.HIGH_ACCURACY, 0);
  assert.strictEqual(BackgroundGeolocation.LOG_DEBUG, 'DEBUG');
  assert.ok(Object.isFrozen(BackgroundGeolocation.events));
  assert.ok(BackgroundGeolocation.events.includes('location'));
});

test('configureAsync resolves through the legacy callback bridge', async () => {
  const options = { interval: 1000 };
  await BackgroundGeolocation.configureAsync(options);

  const configureCall = nativeCalls.find(([name]) => name === 'configure');
  assert.ok(configureCall);
  assert.strictEqual(configureCall[1][0], options);
});

test('configure without callbacks returns a promise', async () => {
  const result = BackgroundGeolocation.configure({ interval: 1000 });
  assert.ok(result instanceof Promise);
  await result;
});

test('getCurrentLocationAsync applies safe defaults', async () => {
  nativeOverrides['getCurrentLocation:impl'] = (success, error, options) => success(options);

  const options = await BackgroundGeolocation.getCurrentLocationAsync();

  assert.deepStrictEqual(options, {
    timeout: 30000,
    maximumAge: 0,
    enableHighAccuracy: true,
  });
});

test('on() validates event names and returns a removable subscription', () => {
  assert.throws(() => BackgroundGeolocation.on('unknown', () => {}), /Unknown event/);

  let counter = 0;
  const subscription = BackgroundGeolocation.on('location', () => counter++);
  emit('location', { latitude: 1 });
  assert.strictEqual(counter, 1);

  subscription.remove();
  emit('location', { latitude: 2 });
  assert.strictEqual(counter, 1);
});

test('once() removes itself after the first event', () => {
  let counter = 0;
  BackgroundGeolocation.once('start', () => counter++);

  emit('start');
  emit('start');

  assert.strictEqual(counter, 1);
});

test('off() removes a single listener', () => {
  let counter = 0;
  const handler = () => counter++;
  BackgroundGeolocation.on('stop', handler);
  BackgroundGeolocation.off('stop', handler);
  emit('stop');
  assert.strictEqual(counter, 0);
});

test('startAsync waits for the native start event', async () => {
  nativeOverrides['checkStatus:impl'] = success => success({ isRunning: false });
  nativeOverrides.start = () => {
    nativeCalls.push(['start', []]);
    setImmediate(() => emit('start', undefined));
    return undefined;
  };

  const promise = BackgroundGeolocation.startAsync({ timeout: 1000 });
  const status = await promise;

  assert.strictEqual(status.isRunning, false);
  assert.ok(nativeCalls.some(([name]) => name === 'start'));
});

test('startAsync resolves immediately when the service is already running', async () => {
  nativeOverrides['checkStatus:impl'] = success => success({ isRunning: true, authorization: 1 });
  nativeOverrides.start = () => {
    throw new Error('start() must not be called when the service is running');
  };

  const status = await BackgroundGeolocation.startAsync();
  assert.strictEqual(status.isRunning, true);
});

test('startAsync rejects with a native error event', async () => {
  nativeOverrides.start = () => {
    setImmediate(() => emit('error', { code: 1, message: 'Permission denied' }));
    return undefined;
  };

  await assert.rejects(
    BackgroundGeolocation.startAsync({ timeout: 1000 }),
    error => error.code === 1 && error.message === 'Permission denied',
  );
});

test('stopAsync resolves when the service is not running', async () => {
  nativeOverrides['checkStatus:impl'] = success => success({ isRunning: false });
  await BackgroundGeolocation.stopAsync();
  assert.ok(!nativeCalls.some(([name]) => name === 'stop'));
});

test('legacy getLogEntries signature is preserved', () => {
  let received;
  BackgroundGeolocation.getLogEntries(50, entries => {
    received = entries;
  });

  const call = nativeCalls.find(([name]) => name === 'getLogEntries');
  assert.ok(call);
  assert.strictEqual(call[1][0], 50);
  assert.strictEqual(call[1][1], 0);
  assert.strictEqual(call[1][2], 'DEBUG');
});

test('deleteLocationAsync validates its argument', async () => {
  await assert.rejects(BackgroundGeolocation.deleteLocationAsync('1'), /locationId/);
});

test('requestActivityRecognitionPermissionAsync calls the native bridge', async () => {
  await BackgroundGeolocation.requestActivityRecognitionPermissionAsync();
  assert.ok(nativeCalls.some(([name]) => name === 'requestActivityRecognitionPermission'));
});

test('startTaskAsync falls back to -1 on Android', async () => {
  nativeOverrides.startTask = undefined;
  const taskKey = await BackgroundGeolocation.startTaskAsync();
  assert.strictEqual(taskKey, -1);
});

test('switchModeAsync resolves after native success callback', async () => {
  await BackgroundGeolocation.switchModeAsync(BackgroundGeolocation.FOREGROUND_MODE);
  const call = nativeCalls.find(([name]) => name === 'switchMode');
  assert.ok(call);
  assert.strictEqual(call[1][0], BackgroundGeolocation.FOREGROUND_MODE);
});

test('getStationaryLocationAsync normalizes missing and null values to null', async () => {
  nativeOverrides['getStationaryLocation:impl'] = success => success();
  assert.strictEqual(await BackgroundGeolocation.getStationaryLocationAsync(), null);

  nativeOverrides['getStationaryLocation:impl'] = success => success(null);
  assert.strictEqual(await BackgroundGeolocation.getStationaryLocationAsync(), null);
});

test('startAsync rejects immediately when authorization is denied', async () => {
  nativeOverrides.start = () => {
    setImmediate(() => emit('authorization', BackgroundGeolocation.NOT_AUTHORIZED));
    return undefined;
  };

  await assert.rejects(
    BackgroundGeolocation.startAsync({ timeout: 5000 }),
    error => error.code === BackgroundGeolocation.PERMISSION_DENIED,
  );
});

test('checkStatus, getStationaryLocation, deleteLocation and switchMode return promises without callbacks', async () => {
  const status = await BackgroundGeolocation.checkStatus();
  assert.strictEqual(status.isRunning, false);

  nativeOverrides['getStationaryLocation:impl'] = success => success(null);
  assert.strictEqual(await BackgroundGeolocation.getStationaryLocation(), null);

  await BackgroundGeolocation.deleteLocation(42);
  assert.ok(nativeCalls.some(([name, args]) => name === 'deleteLocation' && args[0] === 42));

  await BackgroundGeolocation.switchMode(BackgroundGeolocation.BACKGROUND_MODE);
  assert.ok(nativeCalls.some(([name, args]) => name === 'switchMode' && args[0] === BackgroundGeolocation.BACKGROUND_MODE));
});

test('requestActivityRecognitionPermissionAsync resolves when native method is absent', async () => {
  nativeOverrides.requestActivityRecognitionPermission = undefined;
  await BackgroundGeolocation.requestActivityRecognitionPermissionAsync();
});
