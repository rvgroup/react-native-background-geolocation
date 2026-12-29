/*
According to apache license

This is fork of christocracy cordova-plugin-background-geolocation plugin
https://github.com/christocracy/cordova-plugin-background-geolocation

This is a new class
*/

package com.marianhello.bgloc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import com.marianhello.bgloc.data.ConfigurationDAO;
import com.marianhello.bgloc.data.DAOFactory;
import com.marianhello.bgloc.service.LocationServiceIntentBuilder;
import com.marianhello.bgloc.service.LocationWorkerManager;

import org.json.JSONException;

/**
 * BootCompletedReceiver class
 */
public class BootCompletedReceiver extends BroadcastReceiver {
    private static final String TAG = BootCompletedReceiver.class.getName();

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.d(TAG, "Received boot completed");
        ConfigurationDAO dao = DAOFactory.createConfigurationDAO(context);
        Config config = null;

        try {
            config = dao.retrieveConfiguration();
        } catch (JSONException e) {
            //noop
        }

        if (config == null || !Boolean.TRUE.equals(config.getStartOnBoot())) {
            return;
        }

        Log.d(TAG, "Boot completed " + config.toString());
        Log.i(TAG, "Starting service after boot");

        // Mark tracking as started so watchdog/sticky restarts stay consistent.
        if (!Boolean.TRUE.equals(config.getIsStarted())) {
            config.setIsStarted(true);
            try {
                dao.persistConfiguration(config);
            } catch (Exception ex) {
                Log.w(TAG, "Unable to persist started state after boot", ex);
            }
        }

        LocationWorkerManager.ensureTracking(context);

        Intent locationServiceIntent = LocationServiceIntentBuilder.createStartForegroundServiceIntent(context);
        locationServiceIntent.addFlags(Intent.FLAG_FROM_BACKGROUND);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(locationServiceIntent);
            } else {
                context.startService(locationServiceIntent);
            }
            LocationWorkerManager.startWorker(context);
        } catch (Exception ex) {
            // Android 12+ and OEM power managers may reject a foreground
            // service start from BOOT_COMPLETED. Keep tracking through
            // WorkManager instead of crashing the boot receiver.
            Log.w(TAG, "Foreground service start after boot was rejected", ex);
            LocationWorkerManager.beginTracking(context);
            LocationWorkerManager.startWorker(context);
        }
    }
}
