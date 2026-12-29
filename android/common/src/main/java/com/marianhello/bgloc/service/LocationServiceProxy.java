package com.marianhello.bgloc.service;

import android.app.BackgroundServiceStartNotAllowedException;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

import com.marianhello.bgloc.BackgroundGeolocationFacade;
import com.marianhello.bgloc.Config;

public class LocationServiceProxy implements LocationService, LocationServiceInfo {
    private final Context mContext;
    private final LocationServiceIntentBuilder mIntentBuilder;
    private volatile boolean mStartRequested = false;

    public LocationServiceProxy(Context context) {
        mContext = context;
        mIntentBuilder = new LocationServiceIntentBuilder(context);
    }

    @Override
    public void configure(Config config) {
        // do not start service if it was not already started
        // FIXES:
        // https://github.com/mauron85/react-native-background-geolocation/issues/360
        // https://github.com/mauron85/cordova-plugin-background-geolocation/issues/551
        // https://github.com/mauron85/cordova-plugin-background-geolocation/issues/552
        if (!isStarted()) { return; }

        Intent intent = mIntentBuilder
                .setCommand(CommandId.CONFIGURE, config)
                .build();
        executeIntentCommand(intent, false);
    }

    @Override
    public void registerHeadlessTask(String taskRunnerClass) {
        // Persist the runner even when tracking is stopped so a later
        // START_STICKY restart or boot start can restore it. Do not start the
        // service just to store a preference: that would leave a started
        // service without a configured location provider.
        LocationServiceImpl.persistHeadlessTaskRunner(mContext, taskRunnerClass);
        if (!isStarted()) { return; }

        Intent intent = mIntentBuilder
                .setCommand(CommandId.REGISTER_HEADLESS_TASK, taskRunnerClass)
                .build();
        executeIntentCommand(intent, false);
    }

    @Override
    public void startHeadlessTask() {
        if (!isStarted()) { return; }

        Intent intent = mIntentBuilder
                .setCommand(CommandId.START_HEADLESS_TASK)
                .build();
        executeIntentCommand(intent, false);
    }

    @Override
    public void stopHeadlessTask() {
        if (!isStarted()) { return; }

        Intent intent = mIntentBuilder
                .setCommand(CommandId.STOP_HEADLESS_TASK)
                .build();
        executeIntentCommand(intent, false);
    }

    @Override
    public void executeProviderCommand(int command, int arg) {
        if (!isStarted()) { return; }

        Bundle args = new Bundle();
        args.putInt(LocationServiceImpl.EXTRA_PROVIDER_COMMAND, command);
        args.putInt(LocationServiceImpl.EXTRA_PROVIDER_ARGUMENT, arg);
        Intent intent = mIntentBuilder
                .setCommand(CommandId.PROVIDER_COMMAND, args)
                .build();
        executeIntentCommand(intent, false);
    }

    @Override
    public void start() {
        mStartRequested = true;
        Intent intent = mIntentBuilder.setCommand(CommandId.START).build();
//        intent.addFlags(Intent.FLAG_FROM_BACKGROUND);
        // start service to keep service running even if no clients are bound to it
        executeIntentCommand(intent, true);
    }

    @Override
    public void startForegroundService() {
        mStartRequested = true;
        Intent intent = mIntentBuilder.setCommand(CommandId.START_FOREGROUND_SERVICE).build();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mContext.startForegroundService(intent);
            } else {
                mContext.startService(intent);
            }
        } catch (Exception ex) {
            handleStartFailure(ex, true);
        }
    }

    @Override
    public void stop() {
        boolean shouldSendStop = mStartRequested || LocationServiceImpl.isRunning() || isStarted();
        mStartRequested = false;
        if (!shouldSendStop) { return; }

        Intent intent = mIntentBuilder.setCommand(CommandId.STOP).build();
        executeIntentCommand(intent, false);
    }

    @Override
    public void stopForeground() {
        if (!isStarted()) { return; }

        Intent intent = mIntentBuilder.setCommand(CommandId.STOP_FOREGROUND).build();
        executeIntentCommand(intent, false);
    }

    @Override
    public void startForeground() {
        if (!isStarted()) { return; }

        Intent intent = mIntentBuilder.setCommand(CommandId.START_FOREGROUND).build();
        executeIntentCommand(intent, false);
    }

    @Override
    public boolean isStarted() {
        LocationServiceInfo serviceInfo = new LocationServiceInfoImpl(mContext);
        return serviceInfo.isStarted();
    }

    public boolean isRunning() {
        if (isStarted()) {
            return LocationServiceImpl.isRunning();
        }
        return false;
    }

    @Override
    public boolean isBound() {
        LocationServiceInfo serviceInfo = new LocationServiceInfoImpl(mContext);
        return serviceInfo.isBound();
    }

    private void executeIntentCommand(Intent intent, boolean allowWorkerFallback) {
        try {
            mContext.startService(intent);
        } catch (Exception ex) {
            handleStartFailure(ex, allowWorkerFallback);
        }
    }

    private void handleStartFailure(Exception ex, boolean allowWorkerFallback) {
        boolean backgroundStartBlocked =
                ex instanceof IllegalStateException
                || ex instanceof SecurityException
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && ex instanceof BackgroundServiceStartNotAllowedException);

        if (allowWorkerFallback && backgroundStartBlocked && BackgroundGeolocationFacade.isStarted()) {
            // Service start is restricted while the app is in the background.
            // The WorkManager fallback keeps tracking alive.
            LocationWorkerManager.startWorker(mContext);
            return;
        }

        android.util.Log.e("LocationServiceProxy", "Unable to start location service", ex);
    }
}
