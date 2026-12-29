package com.marianhello.bgloc.provider;

import static com.marianhello.utils.SystemUtils.getMuttableIntentFlag;

import android.Manifest;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Build;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import com.google.android.gms.location.ActivityRecognition;
import com.google.android.gms.location.ActivityRecognitionClient;
import com.google.android.gms.location.ActivityRecognitionResult;
import com.google.android.gms.location.DetectedActivity;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.marianhello.bgloc.Config;
import com.marianhello.bgloc.data.BackgroundActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Activity recognition provider built on the current Google Play services
 * location and activity APIs. The previous implementation used the removed
 * GoogleApiClient / FusedLocationApi classes.
 */
public class ActivityRecognitionLocationProvider extends AbstractLocationProvider {

    private static final String TAG = ActivityRecognitionLocationProvider.class.getSimpleName();
    private static final String P_NAME = "com.marianhello.bgloc";
    private static final String DETECTED_ACTIVITY_UPDATE = P_NAME + ".DETECTED_ACTIVITY_UPDATE";

    private FusedLocationProviderClient fusedLocationClient;
    private ActivityRecognitionClient activityRecognitionClient;
    private LocationCallback locationCallback;
    private PendingIntent detectedActivitiesPI;

    private boolean isStarted = false;
    private boolean isTracking = false;
    private int trackingGeneration = 0;
    private boolean isWatchingActivity = false;
    private int activityUpdatesGeneration = 0;
    private boolean activityPermissionWarned = false;

    private DetectedActivity lastActivity = new DetectedActivity(DetectedActivity.UNKNOWN, 100);

    public ActivityRecognitionLocationProvider(Context context) {
        super(context);
        PROVIDER_ID = Config.ACTIVITY_PROVIDER;
    }

    @Override
    public void onCreate() {
        super.onCreate();

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(mContext);
        activityRecognitionClient = ActivityRecognition.getClient(mContext);

        Intent detectedActivitiesIntent = new Intent(DETECTED_ACTIVITY_UPDATE)
                .setPackage(mContext.getPackageName());
        // Activity recognition results are delivered through PendingIntent
        // fill-in extras; the PendingIntent must remain mutable.
        detectedActivitiesPI = PendingIntent.getBroadcast(
                mContext, 9002, detectedActivitiesIntent,
                getMuttableIntentFlag(PendingIntent.FLAG_UPDATE_CURRENT));

        IntentFilter filter = new IntentFilter(DETECTED_ACTIVITY_UPDATE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Activity recognition results are delivered by Google Play
            // services through our explicit PendingIntent.
            mContext.registerReceiver(detectedActivitiesReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            mContext.registerReceiver(detectedActivitiesReceiver, filter);
        }

        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(LocationResult locationResult) {
                if (locationResult == null) {
                    return;
                }
                for (Location location : locationResult.getLocations()) {
                    onLocationChanged(location);
                }
            }
        };
    }

    @Override
    public void onStart() {
        if (isStarted) {
            return;
        }

        logger.info("Start recording");
        isStarted = true;
        attachRecorder();
    }

    @Override
    public void onStop() {
        if (!isStarted) {
            return;
        }

        logger.info("Stop recording");
        isStarted = false;
        lastActivity = new DetectedActivity(DetectedActivity.UNKNOWN, 100);
        detachRecorder();
        stopTracking();
    }

    @Override
    public void onConfigure(Config config) {
        super.onConfigure(config);
        if (isStarted) {
            onStop();
            onStart();
        }
    }

    @Override
    public boolean isStarted() {
        return isStarted;
    }

    public void onLocationChanged(Location location) {
        logger.debug("Location change: {}", location.toString());

        if (mConfig != null && Boolean.TRUE.equals(mConfig.getStopOnStillActivity())
                && lastActivity.getType() == DetectedActivity.STILL) {
            handleStationary(location);
            stopTracking();
            return;
        }

        showDebugToast("acy:" + location.getAccuracy() + ",v:" + location.getSpeed());

        handleLocation(location);
    }

    public void startTracking() {
        if (isTracking || fusedLocationClient == null || mConfig == null) {
            return;
        }

        int priority = translateDesiredAccuracy(mConfig.getDesiredAccuracy());
        long interval = mConfig.getInterval() != null ? mConfig.getInterval() : 60000L;
        long fastestInterval = mConfig.getFastestInterval() != null
                ? mConfig.getFastestInterval() : 120000L;
        float minUpdateDistance = mConfig.getStationaryRadius() != null
                ? Math.max(0f, mConfig.getStationaryRadius()) : 0f;

        LocationRequest locationRequest = new LocationRequest.Builder(priority, interval)
                .setMinUpdateIntervalMillis(Math.min(fastestInterval, interval))
                .setMinUpdateDistanceMeters(minUpdateDistance)
                .build();

        final int generation = ++trackingGeneration;
        // Mark tracking synchronously so a rapid stopTracking() cancels the
        // in-flight request instead of leaking active updates.
        isTracking = true;
        try {
            fusedLocationClient.requestLocationUpdates(
                            locationRequest, locationCallback, Looper.getMainLooper())
                    .addOnSuccessListener(unused -> {
                        if (generation != trackingGeneration) {
                            fusedLocationClient.removeLocationUpdates(locationCallback);
                            return;
                        }
                        logger.debug(
                                "Start tracking with priority={} fastestInterval={} interval={} activitiesInterval={} stopOnStillActivity={}",
                                priority,
                                fastestInterval,
                                interval,
                                mConfig.getActivitiesInterval(),
                                mConfig.getStopOnStillActivity());
                    })
                    .addOnFailureListener(error -> {
                        if (generation == trackingGeneration) {
                            isTracking = false;
                        }
                        if (error instanceof SecurityException) {
                            handleSecurityException((SecurityException) error);
                        } else {
                            logger.error("Location updates failed: {}", error.getMessage());
                        }
                    });
        } catch (SecurityException e) {
            isTracking = false;
            logger.error("Security exception: {}", e.getMessage());
            this.handleSecurityException(e);
        }
    }

    public void stopTracking() {
        trackingGeneration++;
        if (!isTracking || fusedLocationClient == null) {
            return;
        }

        isTracking = false;
        fusedLocationClient.removeLocationUpdates(locationCallback);
    }

    private void attachRecorder() {
        if (!isStarted) {
            return;
        }

        startTracking();

        if (Boolean.TRUE.equals(mConfig.getStopOnStillActivity())) {
            startActivityUpdates();
        }
    }

    private void detachRecorder() {
        stopActivityUpdates();
    }

    private void startActivityUpdates() {
        if (isWatchingActivity || activityRecognitionClient == null) {
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasActivityRecognitionPermission()) {
            if (!activityPermissionWarned) {
                activityPermissionWarned = true;
                logger.warn(
                        "ACTIVITY_RECOGNITION permission is not granted; activity updates are disabled");
            }
            return;
        }

        long interval = mConfig.getActivitiesInterval() != null
                ? mConfig.getActivitiesInterval() : 10000L;

        final int generation = ++activityUpdatesGeneration;
        // Track the requested state synchronously. Waiting for the async
        // success callback caused startActivityUpdates() during a quick
        // stop/start reconfiguration to be ignored while isWatchingActivity
        // was still true.
        isWatchingActivity = true;
        activityRecognitionClient
                .requestActivityUpdates(interval, detectedActivitiesPI)
                .addOnSuccessListener(unused -> {
                    logger.debug("Activity updates requested, interval={}", interval);
                })
                .addOnFailureListener(error -> {
                    if (generation == activityUpdatesGeneration) {
                        isWatchingActivity = false;
                    }
                    logger.error("Activity updates failed: {}", error.getMessage());
                });
    }

    private void stopActivityUpdates() {
        if (!isWatchingActivity || activityRecognitionClient == null) {
            return;
        }

        isWatchingActivity = false;
        activityUpdatesGeneration++;
        activityRecognitionClient
                .removeActivityUpdates(detectedActivitiesPI)
                .addOnFailureListener(error ->
                        logger.error("Removing activity updates failed: {}", error.getMessage()));
    }

    private boolean hasActivityRecognitionPermission() {
        return ContextCompat.checkSelfPermission(
                mContext, Manifest.permission.ACTIVITY_RECOGNITION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Translates a number representing desired accuracy of the geolocation
     * system from the set [0, 10, 100, 1000, 10000].
     */
    private int translateDesiredAccuracy(Integer accuracy) {
        int value = accuracy != null ? accuracy : 100;
        if (value >= 10000) {
            return Priority.PRIORITY_PASSIVE;
        }
        if (value >= 1000) {
            return Priority.PRIORITY_LOW_POWER;
        }
        if (value >= 100) {
            return Priority.PRIORITY_BALANCED_POWER_ACCURACY;
        }
        return Priority.PRIORITY_HIGH_ACCURACY;
    }

    public static DetectedActivity getProbableActivity(List<DetectedActivity> detectedActivities) {
        int highestConfidence = 0;
        DetectedActivity mostLikelyActivity = new DetectedActivity(DetectedActivity.UNKNOWN, 0);

        if (detectedActivities == null) {
            return mostLikelyActivity;
        }

        for (DetectedActivity da : detectedActivities) {
            if (da.getType() == DetectedActivity.TILTING
                    || da.getType() == DetectedActivity.UNKNOWN) {
                continue;
            }
            if (highestConfidence < da.getConfidence()) {
                highestConfidence = da.getConfidence();
                mostLikelyActivity = da;
            }
        }
        return mostLikelyActivity;
    }

    private final BroadcastReceiver detectedActivitiesReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            ActivityRecognitionResult result = ActivityRecognitionResult.extractResult(intent);
            if (result == null) {
                return;
            }

            ArrayList<DetectedActivity> detectedActivities =
                    (ArrayList) result.getProbableActivities();

            // Find the activity with the highest confidence.
            lastActivity = getProbableActivity(detectedActivities);

            logger.debug("Detected activity={} confidence={}",
                    BackgroundActivity.getActivityString(lastActivity.getType()),
                    lastActivity.getConfidence());

            handleActivity(lastActivity);

            if (lastActivity.getType() == DetectedActivity.STILL) {
                showDebugToast("Detected STILL Activity");
                // Stop tracking after the next position is found.
            } else {
                showDebugToast("Detected ACTIVE Activity");
                startTracking();
            }
        }
    };

    @Override
    public void onDestroy() {
        logger.info("Destroying ActivityRecognitionLocationProvider");
        onStop();
        try {
            mContext.unregisterReceiver(detectedActivitiesReceiver);
        } catch (IllegalArgumentException ignored) {
            // Receiver was not registered.
        }
        super.onDestroy();
    }
}
