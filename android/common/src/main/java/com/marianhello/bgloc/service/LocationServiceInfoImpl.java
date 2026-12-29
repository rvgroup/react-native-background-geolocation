package com.marianhello.bgloc.service;

import android.app.ActivityManager;
import android.content.Context;

public class LocationServiceInfoImpl implements LocationServiceInfo {
    private Context mContext;

    public LocationServiceInfoImpl(Context context) {
        mContext = context;
    }

    @Override
    public boolean isStarted() {
        ActivityManager.RunningServiceInfo info = getRunningServiceInfo();
        if (info != null) {
            return info.started;
        }
        return false;
    }

    @Override
    public boolean isBound() {
        ActivityManager.RunningServiceInfo info = getRunningServiceInfo();
        if (info != null) {
            return info.clientCount > 0;
        }
        return false;
    }

    public ActivityManager.RunningServiceInfo getRunningServiceInfo() {
        String serviceName = LocationServiceImpl.class.getName();
        ActivityManager manager = (ActivityManager) mContext.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) {
            return null;
        }
        java.util.List<ActivityManager.RunningServiceInfo> runningServices = manager.getRunningServices(Integer.MAX_VALUE);
        if (runningServices == null) {
            return null;
        }
        for (ActivityManager.RunningServiceInfo info : runningServices) {
            if (info != null && info.service != null && serviceName.equals(info.service.getClassName())) {
                return info;
            }
        }
        return null;
    }
}
