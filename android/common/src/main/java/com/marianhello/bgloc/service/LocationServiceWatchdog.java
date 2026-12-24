package com.marianhello.bgloc.service;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.marianhello.bgloc.Config;
import com.marianhello.bgloc.data.DAOFactory;
import com.marianhello.logging.LoggerManager;

/**
 * Best-effort restart of the tracking service from the WorkManager watchdog.
 * Android 12+ may reject a foreground-service start from the background; in
 * that case the worker keeps providing fallback locations and will retry on a
 * later cycle.
 */
final class LocationServiceWatchdog {
    private static final org.slf4j.Logger logger = LoggerManager.getLogger(LocationServiceWatchdog.class);

    private LocationServiceWatchdog() {}

    static boolean tryRestart(Context context) {
        if (LocationServiceImpl.isRunning()) {
            return false;
        }

        Config config;
        try {
            config = DAOFactory.createConfigurationDAO(context).retrieveConfiguration();
        } catch (Exception ex) {
            logger.warn("Watchdog unable to read configuration: {}", ex.getMessage());
            return false;
        }

        if (config == null || !Boolean.TRUE.equals(config.getIsStarted())) {
            return false;
        }

        Intent intent = LocationServiceIntentBuilder.getInstance(context)
                .setCommand(CommandId.START_FOREGROUND_SERVICE)
                .build();

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
            logger.info("Watchdog requested tracking service restart");
            return true;
        } catch (Exception ex) {
            // Background FGS start restrictions on Android 12+ are expected
            // on some devices/Doze states; fallback worker keeps tracking.
            logger.warn("Watchdog unable to restart tracking service: {}", ex.getMessage());
            return false;
        }
    }
}
