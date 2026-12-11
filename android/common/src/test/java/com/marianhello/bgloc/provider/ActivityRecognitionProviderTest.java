package com.marianhello.bgloc.provider;

import com.google.android.gms.location.DetectedActivity;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

public class ActivityRecognitionProviderTest {

    @Test
    public void ignoresTiltingAndUnknownActivities() {
        ArrayList<DetectedActivity> activities = new ArrayList<>();
        activities.add(new DetectedActivity(DetectedActivity.TILTING, 100));
        activities.add(new DetectedActivity(DetectedActivity.UNKNOWN, 90));
        activities.add(new DetectedActivity(DetectedActivity.WALKING, 40));

        DetectedActivity probable = ActivityRecognitionLocationProvider.getProbableActivity(activities);

        assertEquals(DetectedActivity.WALKING, probable.getType());
        assertEquals(40, probable.getConfidence());
    }

    @Test
    public void returnsUnknownForEmptyInput() {
        DetectedActivity probable = ActivityRecognitionLocationProvider.getProbableActivity(
                Collections.<DetectedActivity>emptyList());

        assertEquals(DetectedActivity.UNKNOWN, probable.getType());
    }
}
