/*
According to apache license

This is fork of christocracy cordova-plugin-background-geolocation plugin
https://github.com/christocracy/cordova-plugin-background-geolocation

This is a new class
*/

package com.marianhello.bgloc.service;

import android.accounts.Account;
import android.app.ForegroundServiceStartNotAllowedException;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Process;
import androidx.annotation.Nullable;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.marianhello.bgloc.BackgroundGeolocationFacade;
import com.marianhello.bgloc.Config;
import com.marianhello.bgloc.ConnectivityListener;
import com.marianhello.bgloc.sync.NotificationHelper;
import com.marianhello.bgloc.PluginException;
import com.marianhello.bgloc.PostLocationTask;
import com.marianhello.bgloc.ResourceResolver;
import com.marianhello.bgloc.data.BackgroundActivity;
import com.marianhello.bgloc.data.BackgroundLocation;
import com.marianhello.bgloc.data.ConfigurationDAO;
import com.marianhello.bgloc.data.DAOFactory;
import com.marianhello.bgloc.data.LocationDAO;
import com.marianhello.bgloc.data.LocationTransform;
import com.marianhello.bgloc.headless.AbstractTaskRunner;
import com.marianhello.bgloc.headless.ActivityTask;
import com.marianhello.bgloc.headless.LocationTask;
import com.marianhello.bgloc.headless.StationaryTask;
import com.marianhello.bgloc.headless.Task;
import com.marianhello.bgloc.headless.TaskRunner;
import com.marianhello.bgloc.headless.TaskRunnerFactory;
import com.marianhello.bgloc.provider.LocationProvider;
import com.marianhello.bgloc.provider.LocationProviderFactory;
import com.marianhello.bgloc.provider.ProviderDelegate;
import com.marianhello.bgloc.sync.AccountHelper;
import com.marianhello.bgloc.sync.SyncService;
import com.marianhello.logging.LoggerManager;
import com.marianhello.logging.UncaughtExceptionLogger;

import org.json.JSONException;

import java.util.Objects;

import static com.marianhello.bgloc.service.LocationServiceIntentBuilder.containsCommand;
import static com.marianhello.bgloc.service.LocationServiceIntentBuilder.containsMessage;
import static com.marianhello.bgloc.service.LocationServiceIntentBuilder.getCommand;
import static com.marianhello.bgloc.service.LocationServiceIntentBuilder.getMessage;

public class LocationServiceImpl extends Service implements ProviderDelegate, LocationService {

    public static final String ACTION_BROADCAST = ".broadcast";

    /**
     * CommandId sent by the service to
     * any registered clients with error.
     */
    public static final int MSG_ON_ERROR = 100;

    /**
     * CommandId sent by the service to
     * any registered clients with the new position.
     */
    public static final int MSG_ON_LOCATION = 101;

    /**
     * CommandId sent by the service to
     * any registered clients whenever the devices enters "stationary-mode"
     */
    public static final int MSG_ON_STATIONARY = 102;

    /**
     * CommandId sent by the service to
     * any registered clients with new detected activity.
     */
    public static final int MSG_ON_ACTIVITY = 103;

    public static final int MSG_ON_SERVICE_STARTED = 104;

    public static final int MSG_ON_SERVICE_STOPPED = 105;

    public static final int MSG_ON_ABORT_REQUESTED = 106;

    public static final int MSG_ON_HTTP_AUTHORIZATION = 107;

    /** notification id */
    private static int NOTIFICATION_ID = 1;

    private ResourceResolver mResolver;
    private Config mConfig;
    private LocationProvider mProvider;
    private Account mSyncAccount;

    private org.slf4j.Logger logger;

    private final IBinder mBinder = new LocalBinder();
    private HandlerThread mHandlerThread;
    private ServiceHandler mServiceHandler;
    private LocationDAO mLocationDAO;
    private static final String HEADLESS_PREFS = "com.marianhello.bgloc.headless";
    private static final String HEADLESS_TASK_RUNNER_KEY = "taskRunnerClass";
    static final String EXTRA_PROVIDER_COMMAND = "provider_command";
    static final String EXTRA_PROVIDER_ARGUMENT = "provider_argument";

    private PostLocationTask mPostLocationTask;
    private String mHeadlessTaskRunnerClass;
    private TaskRunner mHeadlessTaskRunner;

    private long mServiceId = -1;
    private static volatile boolean sIsRunning = false;
    private boolean mIsInForeground = false;
    private volatile long mConfigGeneration = 0;
    private ConnectivityManager.NetworkCallback mNetworkCallback;
    private boolean mConnectivityReceiverRegistered = false;

    private static LocationTransform sLocationTransform;
    private static LocationProviderFactory sLocationProviderFactory;

    private class ServiceHandler extends Handler {
        public ServiceHandler(Looper looper) {
            super(looper);
        }

        @Override
        public void handleMessage(Message msg) {
            super.handleMessage(msg);
        }
    }

    /**
     * When binding to the service, we return an interface to our messenger
     * for sending messages to the service.
     */
    @Override
    public IBinder onBind(Intent intent) {
        logger.debug("Client binds to service");
        return mBinder;
    }

    @Override
    public void onRebind(Intent intent) {
        logger.debug("Client rebinds to service");
        super.onRebind(intent);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        // All clients have unbound with unbindService()
        logger.debug("All clients have been unbound from service");

        return true; // Ensures onRebind() is called when a client re-binds.
    }

    @Override
    public void onCreate() {
        super.onCreate();

        sIsRunning = false;

        UncaughtExceptionLogger.register(this);

        logger = LoggerManager.getLogger(LocationServiceImpl.class);
        logger.info("Creating LocationServiceImpl");

        mHeadlessTaskRunnerClass = getPersistedHeadlessTaskRunner(this);

        mServiceId = System.currentTimeMillis();

        // Start up the thread running the service.  Note that we create a
        // separate thread because the service normally runs in the process's
        // main thread, which we don't want to block.  We also make it
        // background priority so CPU-intensive work will not disrupt our UI.
        if (mHandlerThread == null) {
            mHandlerThread = new HandlerThread("LocationServiceImpl.Thread", Process.THREAD_PRIORITY_BACKGROUND);
        }
        mHandlerThread.start();
        // An Android service handler is a handler running on a specific background thread.
        mServiceHandler = new ServiceHandler(mHandlerThread.getLooper());

        mResolver = ResourceResolver.newInstance(this);

        try {
            mSyncAccount = AccountHelper.CreateSyncAccount(this, mResolver.getAccountName(),
                    mResolver.getAccountType());
        } catch (Exception ex) {
            logger.error("LocationServiceImpl.onCreate:" + ex.getMessage(), ex);
        }

        String authority = mResolver.getAuthority();

        if (mSyncAccount != null) {
            ContentResolver.setIsSyncable(mSyncAccount, authority, 1);
            ContentResolver.setSyncAutomatically(mSyncAccount, authority, true);
        }

        mLocationDAO = DAOFactory.createLocationDAO(this);

        mPostLocationTask = new PostLocationTask(mLocationDAO,
                new PostLocationTask.PostLocationTaskListener() {
                    @Override
                    public void onRequestedAbortUpdates() {
                        handleRequestedAbortUpdates();
                    }

                    @Override
                    public void onHttpAuthorizationUpdates() {
                        handleHttpAuthorizationUpdates();
                    }

                    @Override
                    public void onSyncRequested() {
                        if (mSyncAccount != null) {
                            SyncService.sync(mSyncAccount, mResolver.getAuthority(), false);
                        }
                    }
                }, new ConnectivityListener() {
            @Override
            public boolean hasConnectivity() {
                return isNetworkAvailable();
            }
        });

        registerConnectivityMonitor();
        NotificationHelper.registerServiceChannel(this);
    }

    private void registerConnectivityMonitor() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ConnectivityManager cm =
                    (ConnectivityManager) this.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        if (mPostLocationTask != null) {
                            mPostLocationTask.setHasConnectivity(true);
                        }
                        logger.info("Network condition changed has connectivity: true");
                    }

                    @Override
                    public void onLost(Network network) {
                        boolean hasConnectivity = isNetworkAvailable();
                        if (mPostLocationTask != null) {
                            mPostLocationTask.setHasConnectivity(hasConnectivity);
                        }
                        logger.info("Network condition changed has connectivity: {}", hasConnectivity);
                    }
                };
                try {
                    cm.registerDefaultNetworkCallback(callback);
                    mNetworkCallback = callback;
                    if (mPostLocationTask != null) {
                        mPostLocationTask.setHasConnectivity(isNetworkAvailable());
                    }
                    return;
                } catch (Exception ex) {
                    logger.warn("Unable to register NetworkCallback, falling back to broadcast receiver: {}", ex.getMessage());
                }
            }
        }
        registerReceiver(connectivityChangeReceiver, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
        mConnectivityReceiverRegistered = true;
    }

    private void unregisterConnectivityMonitor() {
        if (mNetworkCallback != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ConnectivityManager cm =
                    (ConnectivityManager) this.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                try {
                    cm.unregisterNetworkCallback(mNetworkCallback);
                } catch (Exception ex) {
                    logger.warn("Unable to unregister NetworkCallback: {}", ex.getMessage());
                }
            }
            mNetworkCallback = null;
        }
        if (mConnectivityReceiverRegistered) {
            unregisterReceiver(connectivityChangeReceiver);
            mConnectivityReceiverRegistered = false;
        }
    }

    @Override
    public void onDestroy() {
        logger.info("Destroying LocationServiceImpl");

        // workaround for issue #276
        if (mProvider != null) {
            try {
                mProvider.onDestroy();
            } catch (Exception ex) {
                logger.error("Location provider destroy failed: {}", ex.getMessage(), ex);
            }
            mProvider = null;
        }
        mIsInForeground = false;
        sIsRunning = false;

        if (mHandlerThread != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                mHandlerThread.quitSafely();
            } else {
                mHandlerThread.quit(); //sorry
            }
        }

        if (mPostLocationTask != null) {
            mPostLocationTask.shutdown();
        }

        try {
            if (Boolean.TRUE.equals(getConfig().getStopOnTerminate())) {
                LocationWorkerManager.stopWorker(this);
            }
        } catch (Exception ex) {
            logger.warn("Unable to stop worker on service destroy: {}", ex.getMessage());
        }

        unregisterConnectivityMonitor();

        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        logger.debug("Task has been removed");
        // workaround for issue #276
        Config config = getConfig();
        if (config.getStopOnTerminate()) {
            logger.info("Stopping self");
            LocationWorkerManager.stopWorker(this);
            stopSelf();
        } else {
            logger.info("Continue running in background");
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || !containsCommand(intent)) {
            Config config = getConfig();
            if (!Boolean.TRUE.equals(config.getIsStarted()) && !Boolean.TRUE.equals(config.getStartOnBoot())) {
                logger.info("Ignoring sticky restart because tracking is not active");
                stopSelf();
                return START_NOT_STICKY;
            }
            // when service was killed and restarted we will restart service
            start();
            startHeadlessTask();
            return START_STICKY;
        }

        boolean containsCommand = containsCommand(intent);
        logger.debug(
                String.format("Service in [%s] state. cmdId: [%s]. startId: [%d]",
                        sIsRunning ? "STARTED" : "NOT STARTED",
                        containsCommand ? getCommand(intent).getId() : "N/A",
                        startId)
        );

        if (containsCommand) {
            LocationServiceIntentBuilder.Command cmd = getCommand(intent);
            processCommand(cmd.getId(), cmd.getArgument());
        }

        if (containsMessage(intent)) {
            processMessage(getMessage(intent));
        }

        return START_STICKY;
    }

    private void processMessage(String message) {
        // currently we do not process any message
    }

    private void processCommand(int command, Object arg) {
        try {
            switch (command) {
                case CommandId.START:
                    start();
                    break;
                case CommandId.START_FOREGROUND_SERVICE:
                    startForegroundService();
                    break;
                case CommandId.STOP:
                    stop();
                    break;
                case CommandId.CONFIGURE:
                    configure((Config) arg);
                    break;
                case CommandId.STOP_FOREGROUND:
                    stopForeground();
                    break;
                case CommandId.START_FOREGROUND:
                    startForeground();
                    break;
                case CommandId.REGISTER_HEADLESS_TASK:
                    registerHeadlessTask((String) arg);
                    break;
                case CommandId.START_HEADLESS_TASK:
                    startHeadlessTask();
                    break;
                case CommandId.STOP_HEADLESS_TASK:
                    stopHeadlessTask();
                    break;
                case CommandId.PROVIDER_COMMAND:
                    if (arg instanceof Bundle) {
                        Bundle providerArgs = (Bundle) arg;
                        executeProviderCommand(
                                providerArgs.getInt(EXTRA_PROVIDER_COMMAND, -1),
                                providerArgs.getInt(EXTRA_PROVIDER_ARGUMENT, 0));
                    }
                    break;
            }
        } catch (Exception e) {
            logger.error("processCommand: exception", e);
        }
    }

    @Override
    public synchronized void start() {
        if (sIsRunning) {
            return;
        }

        if (mConfig == null) {
            logger.warn("Attempt to start unconfigured service. Will use stored or default.");
            mConfig = getConfig();
            // TODO: throw JSONException if config cannot be obtained from db
        }

        logger.debug("Will start service with: {}", mConfig.toString());

        mPostLocationTask.setConfig(mConfig);
        mPostLocationTask.clearQueue();

        String persistedHeadlessRunner = getPersistedHeadlessTaskRunner(this);
        if (persistedHeadlessRunner != null) {
            mHeadlessTaskRunnerClass = persistedHeadlessRunner;
        }

        // A service instance may have been stopped and restarted before
        // onDestroy() ran. Tear down the previous provider so its receivers,
        // alarms and tone generator are not leaked.
        if (mProvider != null) {
            try {
                mProvider.onDestroy();
            } catch (Exception ex) {
                logger.error("Previous location provider destroy failed: {}", ex.getMessage(), ex);
            }
            mProvider = null;
        }

        LocationProviderFactory spf = sLocationProviderFactory != null
                ? sLocationProviderFactory : new LocationProviderFactory(this);
        LocationProvider provider = spf.getInstance(mConfig.getLocationProvider());
        provider.setDelegate(this);
        provider.onCreate();
        provider.onConfigure(mConfig);

        mProvider = provider;
        mIsInForeground = false;
        sIsRunning = true;
        if (!BackgroundGeolocationFacade.isUiActive()
                && mHeadlessTaskRunner == null
                && mHeadlessTaskRunnerClass != null) {
            // Restarted from watchdog/boot without a live UI Activity: ensure
            // headless JS delivery is enabled immediately.
            startHeadlessTask();
        }
        provider.onStart();
        if (Boolean.TRUE.equals(mConfig.getStartForeground())) {
            startForeground();
        }

        Bundle bundle = new Bundle();
        bundle.putInt("action", MSG_ON_SERVICE_STARTED);
        bundle.putLong("serviceId", mServiceId);
        broadcastMessage(bundle);
    }

    @Override
    public synchronized void startForegroundService() {
        start();
        startForeground();
    }

    @Override
    public synchronized void stop() {
        if (!sIsRunning) {
            // The service can be alive without an active provider (for
            // example after a failed start). Still tear it down so it does
            // not stay started as START_STICKY.
            stopForeground(STOP_FOREGROUND_REMOVE);
            mIsInForeground = false;
            stopSelf();
            return;
        }

        if (mProvider != null) {
            try {
                mProvider.onStop();
            } catch (Exception ex) {
                logger.error("Location provider stop failed: {}", ex.getMessage(), ex);
            }
        }

        // The service can also be stopped from the foreground notification
        // action, bypassing BackgroundGeolocationFacade.stop().
        LocationWorkerManager.stopWorker(this);
        BackgroundGeolocationFacade.onServiceStopped();
        try {
            Config config = getConfig();
            config.setIsStarted(false);
            DAOFactory.createConfigurationDAO(this).persistConfiguration(config);
        } catch (Exception ex) {
            logger.warn("Unable to persist stopped state: {}", ex.getMessage());
        }

        stopForeground(STOP_FOREGROUND_REMOVE);
        mIsInForeground = false;
        sIsRunning = false;
        stopSelf();

        broadcastMessage(MSG_ON_SERVICE_STOPPED);
    }

    @Override
    public synchronized void startForeground() {
        // https://stackoverflow.com/questions/70044393/fatal-android-12-exception-startforegroundservice-not-allowed-due-to-mallows
        if (sIsRunning && !mIsInForeground) {
            Config config = getConfig();
            Notification notification = new NotificationHelper.NotificationFactory(this).getNotification(
                    config.getNotificationTitle(),
                    config.getNotificationText(),
                    config.getLargeNotificationIcon(),
                    config.getSmallNotificationIcon(),
                    config.getNotificationIconColor());

            if (!NotificationHelper.areNotificationsEnabled(this)) {
                logger.warn("POST_NOTIFICATIONS is not granted; the foreground notification may not be visible");
            }

            if (mProvider != null) {
                mProvider.onCommand(LocationProvider.CMD_SWITCH_MODE,
                        LocationProvider.FOREGROUND_MODE);
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    super.startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
                } else {
                    super.startForeground(NOTIFICATION_ID, notification);
                }

                mIsInForeground = true;
            } catch (Exception ex) {
                // Android 12+ can reject a foreground service started from the
                // background. Android 14+ can also reject an undeclared or
                // unauthorized foreground service type. Keep tracking through
                // WorkManager instead of crashing the process.
                boolean foregroundUnavailable =
                        ex instanceof SecurityException
                        || ex instanceof IllegalStateException
                        || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            && ex instanceof ForegroundServiceStartNotAllowedException)
                        || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                            && "android.app.MissingForegroundServiceTypeException".equals(ex.getClass().getName()));

                if (foregroundUnavailable && BackgroundGeolocationFacade.isStarted()) {
                    logger.warn("Foreground service is unavailable, falling back to WorkManager: {}", ex.getMessage());
                    if (mProvider != null) {
                        mProvider.onCommand(LocationProvider.CMD_SWITCH_MODE,
                                LocationProvider.BACKGROUND_MODE);
                    }
                    LocationWorkerManager.startWorker(this);
                    return;
                }

                logger.error("Starting foreground service failed", ex);
            }
        }
    }

    @Override
    public synchronized void stopForeground() {
        if (sIsRunning && mIsInForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            if (mProvider != null) {
                mProvider.onCommand(LocationProvider.CMD_SWITCH_MODE,
                        LocationProvider.BACKGROUND_MODE);
            }
            mIsInForeground = false;
        }
    }

    @Override
    public synchronized void configure(Config config) {
        if (mConfig == null) {
            mConfig = config;
            return;
        }

        final Config previousConfig = mConfig;
        final Config newConfig = config;
        mConfig = newConfig;
        final long generation = ++mConfigGeneration;

        mPostLocationTask.setConfig(newConfig);

        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                synchronized (LocationServiceImpl.this) {
                    if (generation != mConfigGeneration) {
                        // A newer configuration has already been queued.
                        return;
                    }
                    if (!sIsRunning) {
                        // Service is not started (or has already stopped). The
                        // configuration is stored in mConfig and will be applied
                        // by start(), which creates the location provider.
                        return;
                    }

                    try {
                        boolean wasForeground = Boolean.TRUE.equals(previousConfig.getStartForeground());
                        boolean isForeground = Boolean.TRUE.equals(newConfig.getStartForeground());

                        if (wasForeground && !isForeground) {
                            stopForeground();
                        }

                        if (isForeground) {
                            if (!mIsInForeground) {
                                // Not currently in foreground (either toggled on or a previous
                                // background startForeground() failed): promote now.
                                startForeground();
                            } else {
                                // Already running in foreground: update existing notification.
                                Notification notification = new NotificationHelper.NotificationFactory(LocationServiceImpl.this).getNotification(
                                        newConfig.getNotificationTitle(),
                                        newConfig.getNotificationText(),
                                        newConfig.getLargeNotificationIcon(),
                                        newConfig.getSmallNotificationIcon(),
                                        newConfig.getNotificationIconColor());

                                NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                                if (notificationManager != null) {
                                    notificationManager.notify(NOTIFICATION_ID, notification);
                                }
                            }
                        }

                        if (mProvider == null) {
                            logger.warn("Location provider is not initialized; creating provider for current configuration");
                            LocationProvider provider = new LocationProviderFactory(LocationServiceImpl.this)
                                    .getInstance(newConfig.getLocationProvider());
                            provider.setDelegate(LocationServiceImpl.this);
                            provider.onCreate();
                            provider.onConfigure(newConfig);
                            mProvider = provider;
                            provider.onStart();
                            return;
                        }

                        if (!Objects.equals(previousConfig.getLocationProvider(), newConfig.getLocationProvider())) {
                            boolean shouldStart = mProvider.isStarted();
                            LocationProvider oldProvider = mProvider;
                            mProvider = null;
                            try {
                                oldProvider.onDestroy();
                            } catch (Exception ex) {
                                logger.error("Previous location provider destroy failed: {}", ex.getMessage(), ex);
                            }
                            LocationProvider provider = new LocationProviderFactory(LocationServiceImpl.this)
                                    .getInstance(newConfig.getLocationProvider());
                            provider.setDelegate(LocationServiceImpl.this);
                            provider.onCreate();
                            provider.onConfigure(newConfig);
                            mProvider = provider;
                            if (shouldStart) {
                                provider.onStart();
                            }
                        } else {
                            mProvider.onConfigure(newConfig);
                        }
                    } catch (Exception ex) {
                        logger.error("Applying configuration failed: {}", ex.getMessage(), ex);
                    }
                }
            }
        });
    }

    @Override
    public synchronized void registerHeadlessTask(String taskRunnerClass) {
        logger.debug("Registering headless task");
        mHeadlessTaskRunnerClass = taskRunnerClass;
        persistHeadlessTaskRunner(this, taskRunnerClass);
    }

    static String getPersistedHeadlessTaskRunner(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(HEADLESS_PREFS, Context.MODE_PRIVATE)
                .getString(HEADLESS_TASK_RUNNER_KEY, null);
    }

    static void persistHeadlessTaskRunner(Context context, String taskRunnerClass) {
        android.content.SharedPreferences.Editor editor = context.getApplicationContext()
                .getSharedPreferences(HEADLESS_PREFS, Context.MODE_PRIVATE)
                .edit();
        if (taskRunnerClass == null) {
            editor.remove(HEADLESS_TASK_RUNNER_KEY);
        } else {
            editor.putString(HEADLESS_TASK_RUNNER_KEY, taskRunnerClass);
        }
        editor.apply();
    }

    @Override
    public synchronized void startHeadlessTask() {
        if (mHeadlessTaskRunnerClass != null) {
            TaskRunnerFactory trf = new TaskRunnerFactory();
            try {
                mHeadlessTaskRunner = trf.getTaskRunner(mHeadlessTaskRunnerClass);
                ((AbstractTaskRunner) mHeadlessTaskRunner).setContext(this);
            } catch (Exception e) {
                logger.error("Headless task start failed: {}", e.getMessage());
            }
        }
    }

    @Override
    public synchronized void stopHeadlessTask() {
        mHeadlessTaskRunner = null;
    }

    @Override
    public synchronized void executeProviderCommand(final int command, final int arg1) {
        if (mProvider == null) {
            return;
        }

        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                if (mProvider != null) {
                    mProvider.onCommand(command, arg1);
                }
            }
        });
    }

    public static void broadcastLocation(Context context, BackgroundLocation location) {
        Bundle bundle = new Bundle();
        bundle.putInt("action", MSG_ON_LOCATION);
        bundle.putParcelable("payload", location);
        LocationServiceImpl.broadcastBundle(context, bundle);
    }

    /**
     * Deliver a fallback location obtained by {@link LocationWorker} when the
     * foreground service is not running. Persists to SQLite (assigning an id),
     * notifies any live UI receiver, invokes the persisted headless task runner
     * when no UI is active, and queues HTTP sync if configured.
     */
    static void deliverWorkerLocation(Context context, BackgroundLocation location) {
        if (context == null || location == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        org.slf4j.Logger log = LoggerManager.getLogger(LocationServiceImpl.class);

        if (sLocationTransform != null) {
            location = sLocationTransform.transformLocationBeforeCommit(appContext, location);
            if (location == null) {
                log.debug("Skipping worker location as requested by locationTransform");
                return;
            }
        }

        Config config = null;
        try {
            config = DAOFactory.createConfigurationDAO(appContext).retrieveConfiguration();
        } catch (Exception ex) {
            log.warn("Worker unable to load configuration: {}", ex.getMessage());
        }
        if (config == null) {
            config = Config.getDefault();
        }

        long locationId = -1;
        LocationDAO locationDAO = null;
        try {
            locationDAO = DAOFactory.createLocationDAO(appContext);
            Integer maxLocations = config.getMaxLocations();
            locationId = maxLocations != null
                    ? locationDAO.persistLocation(location, maxLocations)
                    : locationDAO.persistLocation(location);
            if (locationId >= 0) {
                location.setLocationId(locationId);
            }
        } catch (Exception ex) {
            log.warn("Worker unable to persist location: {}", ex.getMessage());
        }

        broadcastLocation(appContext, location);

        if (!BackgroundGeolocationFacade.isUiActive()) {
            String runnerClass = getPersistedHeadlessTaskRunner(appContext);
            if (runnerClass != null) {
                try {
                    TaskRunner runner = new TaskRunnerFactory().getTaskRunner(runnerClass);
                    if (runner instanceof AbstractTaskRunner) {
                        ((AbstractTaskRunner) runner).setContext(appContext);
                    }
                    runner.runTask(new LocationTask(location) {
                        @Override
                        public void onError(String errorMessage) {
                            log.error("Worker headless location task error: {}", errorMessage);
                        }

                        @Override
                        public void onResult(String value) {
                            log.debug("Worker headless location task result: {}", value);
                        }
                    });
                } catch (Exception ex) {
                    log.error("Worker headless task execution failed: {}", ex.getMessage());
                }
            }
        }

        if (locationDAO != null && locationId >= 0 && (config.hasValidUrl() || config.hasValidSyncUrl())) {
            try {
                locationDAO.updateLocationForSync(locationId);
                if (config.hasValidSyncUrl()) {
                    long syncCount = locationDAO.getLocationsForSyncCount(System.currentTimeMillis());
                    Integer threshold = config.getSyncThreshold();
                    if (threshold == null || syncCount >= threshold) {
                        ResourceResolver resolver = ResourceResolver.newInstance(appContext);
                        Account account = AccountHelper.CreateSyncAccount(
                                appContext, resolver.getAccountName(), resolver.getAccountType());
                        if (account != null) {
                            SyncService.sync(account, resolver.getAuthority(), false);
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Worker unable to queue location sync: {}", ex.getMessage());
            }
        }
    }

    @Override
    public void onLocation(BackgroundLocation location) {
        logger.debug("New location {}", location.toString());

        location = transformLocation(location);
        if (location == null) {
            logger.debug("Skipping location as requested by the locationTransform");
            return;
        }

        // Persist synchronously first so location.getLocationId() is populated
        // in both live JS events and headless task payloads.
        mPostLocationTask.persist(location);

        broadcastLocation(getApplicationContext(), location);

        runHeadlessTask(new LocationTask(location) {
            @Override
            public void onError(String errorMessage) {
                logger.error("Location task error: {}", errorMessage);
            }

            @Override
            public void onResult(String value) {
                logger.debug("Location task result: {}", value);
            }
        });

        mPostLocationTask.enqueue(location);
    }

    @Override
    public void onStationary(BackgroundLocation location) {
        logger.debug("New stationary {}", location.toString());

        location = transformLocation(location);
        if (location == null) {
            logger.debug("Skipping location as requested by the locationTransform");
            return;
        }

        mPostLocationTask.persist(location);

        Bundle bundle = new Bundle();
        bundle.putInt("action", MSG_ON_STATIONARY);
        bundle.putParcelable("payload", location);
        broadcastMessage(bundle);

        runHeadlessTask(new StationaryTask(location){
            @Override
            public void onError(String errorMessage) {
                logger.error("Stationary task error: {}", errorMessage);
            }

            @Override
            public void onResult(String value) {
                logger.debug("Stationary task result: {}", value);
            }
        });

        mPostLocationTask.enqueue(location);
    }

    @Override
    public void onActivity(BackgroundActivity activity) {
        logger.debug("New activity {}", activity.toString());

        Bundle bundle = new Bundle();
        bundle.putInt("action", MSG_ON_ACTIVITY);
        bundle.putParcelable("payload", activity);
        broadcastMessage(bundle);

        runHeadlessTask(new ActivityTask(activity){
            @Override
            public void onError(String errorMessage) {
                logger.error("Activity task error: {}", errorMessage);
            }

            @Override
            public void onResult(String value) {
                logger.debug("Activity task result: {}", value);
            }
        });
    }

    @Override
    public void onError(PluginException error) {
        Bundle bundle = new Bundle();
        bundle.putInt("action", MSG_ON_ERROR);
        bundle.putBundle("payload", error.toBundle());
        broadcastMessage(bundle);
    }

    private void broadcastMessage(int msgId) {
        Bundle bundle = new Bundle();
        bundle.putInt("action", msgId);
        broadcastMessage(bundle);
    }

    private void broadcastMessage(Bundle bundle) {
        broadcastBundle(getApplicationContext(), bundle);
    }

    private static void broadcastBundle(Context context, Bundle bundle) {
        Intent intent = new Intent(ACTION_BROADCAST);
        intent.putExtras(bundle);
        LocalBroadcastManager.getInstance(context).sendBroadcast(intent);
    }

    @Override
    public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // CONNECTIVITY_ACTION is a protected system broadcast, so an
            // unexported receiver still receives it.
            return super.registerReceiver(receiver, filter, null, mServiceHandler, Context.RECEIVER_NOT_EXPORTED);
        } else {
            return super.registerReceiver(receiver, filter, null, mServiceHandler);
        }
    }

    @Override
    public void unregisterReceiver(BroadcastReceiver receiver) {
        try {
            super.unregisterReceiver(receiver);
        } catch (IllegalArgumentException ex) {
            // if was not registered ignore exception
        }
    }

    public Config getConfig() {
        Config config = mConfig;
        if (config == null) {
            ConfigurationDAO dao = DAOFactory.createConfigurationDAO(this);
            try {
                config = dao.retrieveConfiguration();
            } catch (JSONException e) {
                logger.error("Config exception: {}", e.getMessage());
            }
        }

        if (config == null) {
            config = Config.getDefault();
        }

        mConfig = config;
        return mConfig;
    }

    public static void setLocationProviderFactory(LocationProviderFactory factory) {
        sLocationProviderFactory = factory;
    }

    private void runHeadlessTask(Task task) {
        TaskRunner runner = mHeadlessTaskRunner;
        if (runner == null) {
            return;
        }

        logger.debug("Running headless task: {}", task);
        try {
            runner.runTask(task);
        } catch (Exception ex) {
            logger.error("Headless task execution failed: {}", ex.getMessage(), ex);
            task.onError(ex.getMessage());
        }
    }

    /**
     * Class used for the client Binder.  Since this service runs in the same process as its
     * clients, we don't need to deal with IPC.
     */
    public class LocalBinder extends Binder {
        public LocationServiceImpl getService() {
            return LocationServiceImpl.this;
        }
    }

    private BackgroundLocation transformLocation(BackgroundLocation location) {
        if (sLocationTransform != null) {
            return sLocationTransform.transformLocationBeforeCommit(this, location);
        }

        return location;
    }

    private void postLocation(BackgroundLocation location) {
        mPostLocationTask.add(location);
    }

    public void handleRequestedAbortUpdates() {
        broadcastMessage(MSG_ON_ABORT_REQUESTED);
    }

    public void handleHttpAuthorizationUpdates() {
        broadcastMessage(MSG_ON_HTTP_AUTHORIZATION);
    }

    /**
     * Broadcast receiver which detects connectivity change condition
     */
    private BroadcastReceiver connectivityChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            boolean hasConnectivity = isNetworkAvailable();
            mPostLocationTask.setHasConnectivity(hasConnectivity);
            logger.info("Network condition changed has connectivity: {}", hasConnectivity);
        }
    };

    private boolean isNetworkAvailable() {
        ConnectivityManager cm =
                (ConnectivityManager) this.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network network = cm.getActiveNetwork();
            if (network == null) {
                return false;
            }
            NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
            // Do not hard-require NET_CAPABILITY_VALIDATED: on networks where
            // Google's connectivity check endpoint is blocked, the user's own
            // backend can still be reachable.
            return capabilities != null
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        }

        return true;
    }

    public long getServiceId() {
        return mServiceId;
    }

    public boolean isBound() {
        LocationServiceInfo info = new LocationServiceInfoImpl(this);
        return info.isBound();
    }

    public static boolean isRunning() {
        return sIsRunning;
    }

    public static void setLocationTransform(@Nullable LocationTransform transform) {
        sLocationTransform = transform;
    }

    public static @Nullable LocationTransform getLocationTransform() {
        return sLocationTransform;
    }
}
