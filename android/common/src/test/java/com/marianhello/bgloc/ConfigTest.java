package com.marianhello.bgloc;

import android.os.Parcel;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.HashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 30)
public class ConfigTest {
    @Test
    public void mergeAllowsClearingNotificationOptions() {
        Config stored = Config.getDefault();
        stored.setNotificationTitle("Title");
        stored.setNotificationText("Text");
        stored.setLargeNotificationIcon("large_icon");
        stored.setSmallNotificationIcon("small_icon");
        stored.setNotificationIconColor("#ff0000");

        Config patch = new Config();
        patch.setNotificationTitle(Config.NullString);
        patch.setNotificationText("");
        patch.setLargeNotificationIcon(Config.NullString);
        patch.setSmallNotificationIcon("");
        patch.setNotificationIconColor(Config.NullString);

        Config merged = Config.merge(stored, patch);

        assertTrue(Config.isNullString(merged.getNotificationTitle()));
        assertTrue(Config.isNullString(merged.getNotificationText()));
        assertTrue(Config.isNullString(merged.getLargeNotificationIcon()));
        assertTrue(Config.isNullString(merged.getSmallNotificationIcon()));
        assertTrue(Config.isNullString(merged.getNotificationIconColor()));
    }

    @Test
    public void nullStringDetectionDoesNotUseReferenceIdentity() {
        assertTrue(Config.isNullString(new String("")));
        assertTrue(Config.isNullString(""));
        assertTrue(Config.isNullString(null));
        assertFalse(Config.isNullString("value"));
    }

    @Test
    public void partialConfigParcelRoundTripDoesNotUnboxNulls() {
        Config partial = new Config();
        partial.setNotificationTitle("Title");
        partial.setDebugging(true);
        partial.setHttpHeaders(new HashMap<String, String>() {{
            put("X-Test", "value");
        }});

        Parcel parcel = Parcel.obtain();
        try {
            partial.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            Config restored = Config.CREATOR.createFromParcel(parcel);

            assertEquals("Title", restored.getNotificationTitle());
            assertTrue(restored.isDebugging());
            assertEquals("value", restored.getHttpHeaders().get("X-Test"));
            assertFalse(restored.hasStationaryRadius());
            assertFalse(restored.hasInterval());
            assertFalse(restored.hasLocationProvider());
            assertNull(restored.getUrl());
        } finally {
            parcel.recycle();
        }
    }
}
