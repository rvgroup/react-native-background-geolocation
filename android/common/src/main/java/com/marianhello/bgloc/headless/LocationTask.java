package com.marianhello.bgloc.headless;

import android.os.Bundle;

import com.marianhello.bgloc.data.BackgroundLocation;
import com.marianhello.utils.Convert;

import org.json.JSONException;

public abstract class LocationTask extends Task {
    protected BackgroundLocation mLocation;

    public LocationTask(BackgroundLocation location) {
        mLocation = location;
    }

    @Override
    public String getName() {
        return "location";
    }

    @Override
    public Bundle getBundle() {
        Bundle bundle = new Bundle();
        Bundle params = new Bundle();

        Long locationId = mLocation.getLocationId();
        if (locationId != null) params.putInt("id", Convert.safeLongToInt(locationId));
        params.putString("provider", mLocation.getProvider());
        Integer locationProvider = mLocation.getLocationProvider();
        if (locationProvider != null) params.putInt("locationProvider", locationProvider);
        params.putDouble("time", (double) mLocation.getTime());
        params.putDouble("elapsedRealtimeNanos", (double) mLocation.getElapsedRealtimeNanos());
        params.putDouble("latitude", mLocation.getLatitude());
        params.putDouble("longitude", mLocation.getLongitude());
        if (mLocation.hasAccuracy()) params.putFloat("accuracy", mLocation.getAccuracy());
        if (mLocation.hasSpeed()) params.putFloat("speed", mLocation.getSpeed());
        if (mLocation.hasAltitude()) params.putDouble("altitude", mLocation.getAltitude());
        if (mLocation.hasBearing()) params.putFloat("bearing", mLocation.getBearing());
        if (mLocation.hasRadius()) params.putFloat("radius", mLocation.getRadius());
        if (mLocation.hasIsFromMockProvider()) params.putBoolean("isFromMockProvider", mLocation.isFromMockProvider());
        if (mLocation.hasMockLocationsEnabled()) params.putBoolean("mockLocationsEnabled", mLocation.areMockLocationsEnabled());

        bundle.putString("name", getName());
        bundle.putBundle("params", params);

        return bundle;
    }

    @Override
    public String toString() {
        if (mLocation == null) {
            return null;
        }

        try {
            return mLocation.toJSONObject().toString();
        } catch (JSONException e) {
            onError("Error processing params: " + e.getMessage());
        }

        return null;
    }
}
