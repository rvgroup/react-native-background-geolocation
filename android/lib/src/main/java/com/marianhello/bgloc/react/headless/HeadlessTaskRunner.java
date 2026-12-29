package com.marianhello.bgloc.react.headless;

import android.content.Intent;
import android.util.Log;

import com.facebook.react.HeadlessJsTaskService;
import com.marianhello.bgloc.headless.Task;
import com.marianhello.bgloc.headless.AbstractTaskRunner;

public class HeadlessTaskRunner extends AbstractTaskRunner {
    private static final String TAG = HeadlessTaskRunner.class.getSimpleName();

    @Override
    public void runTask(Task task) {
        if (mContext == null || task == null) {
            return;
        }
        Intent service = new Intent(mContext, HeadlessService.class);
        service.putExtras(task.getBundle());
        try {
            HeadlessJsTaskService.acquireWakeLockNow(mContext);
        } catch (Exception ex) {
            // WAKE_LOCK might be missing or restricted; proceed anyway.
            Log.w(TAG, "Unable to acquire headless wakelock: " + ex.getMessage());
        }
        try {
            mContext.startService(service);
        } catch (Exception ex) {
            // Android 12+ can reject starting a background service when no
            // foreground service is active (e.g. WorkManager fallback). The
            // location is already persisted in SQLite for recovery on resume.
            Log.w(TAG, "Unable to start HeadlessService: " + ex.getMessage());
            task.onError("Unable to start HeadlessService: " + ex.getMessage());
        }
    }
}
