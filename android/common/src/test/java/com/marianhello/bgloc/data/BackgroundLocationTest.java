package com.marianhello.bgloc.data;

import android.os.Bundle;
import android.os.Parcel;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class BackgroundLocationTest {
    @Test
    public void partialLocationParcelRoundTripDoesNotUnboxNulls() {
        BackgroundLocation location = new BackgroundLocation();
        location.setProvider("gps");
        location.setTime(1234L);
        location.setLatitude(55.75);
        location.setLongitude(37.62);
        location.setAccuracy(5.0f);

        Parcel parcel = Parcel.obtain();
        try {
            location.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            BackgroundLocation restored = BackgroundLocation.CREATOR.createFromParcel(parcel);

            assertNull(restored.getLocationId());
            assertNull(restored.getLocationProvider());
            assertNull(restored.getBatchStartMillis());
            assertEquals("gps", restored.getProvider());
            assertEquals(1234L, restored.getTime());
            assertEquals(55.75, restored.getLatitude(), 0.000001);
            assertEquals(37.62, restored.getLongitude(), 0.000001);
            assertEquals(5.0f, restored.getAccuracy(), 0.000001f);
            assertEquals(BackgroundLocation.POST_PENDING, restored.getStatus());
        } finally {
            parcel.recycle();
        }
    }

    @Test
    public void populatedLocationParcelRoundTripPreservesIdsAndExtras() {
        BackgroundLocation location = new BackgroundLocation(1, new android.location.Location("gps"));
        location.setLocationId(42L);
        location.setBatchStartMillis(99L);
        Bundle extras = new Bundle();
        extras.putString("key", "value");
        location.setExtras(extras);

        Parcel parcel = Parcel.obtain();
        try {
            location.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            BackgroundLocation restored = BackgroundLocation.CREATOR.createFromParcel(parcel);

            assertEquals(Long.valueOf(42L), restored.getLocationId());
            assertEquals(Integer.valueOf(1), restored.getLocationProvider());
            assertEquals(Long.valueOf(99L), restored.getBatchStartMillis());
            assertEquals("value", restored.getExtras().getString("key"));
        } finally {
            parcel.recycle();
        }
    }
}
