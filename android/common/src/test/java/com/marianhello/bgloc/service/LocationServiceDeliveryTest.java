package com.marianhello.bgloc.service;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Looper;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.marianhello.bgloc.BackgroundGeolocationFacade;
import com.marianhello.bgloc.Config;
import com.marianhello.bgloc.ResourceResolver;
import com.marianhello.bgloc.data.BackgroundLocation;
import com.marianhello.bgloc.data.DAOFactory;
import com.marianhello.bgloc.data.provider.LocationContentProvider;
import com.marianhello.bgloc.headless.AbstractTaskRunner;
import com.marianhello.bgloc.headless.LocationTask;
import com.marianhello.bgloc.headless.Task;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 30)
public class LocationServiceDeliveryTest {

    public static class RecordingTaskRunner extends AbstractTaskRunner {
        static final List<Task> tasks = new ArrayList<>();

        @Override
        public void runTask(Task task) {
            tasks.add(task);
        }
    }

    private Application app;

    @Before
    public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        String authority = ResourceResolver.newInstance(app).getAuthority();
        Robolectric.buildContentProvider(LocationContentProvider.class).create(authority);
        RecordingTaskRunner.tasks.clear();
        LocationServiceImpl.persistHeadlessTaskRunner(app, null);
        Config config = Config.getDefault();
        DAOFactory.createConfigurationDAO(app).persistConfiguration(config);
        DAOFactory.createLocationDAO(app).deleteAllLocations();
    }

    @After
    public void tearDown() throws Exception {
        LocationServiceImpl.persistHeadlessTaskRunner(app, null);
        setUiActive(false);
    }

    private static void setUiActive(boolean active) throws Exception {
        java.lang.reflect.Field field = BackgroundGeolocationFacade.class.getDeclaredField("sUiActive");
        field.setAccessible(true);
        field.setBoolean(null, active);
    }

    @Test
    public void locationTaskBundleIncludesIdDoubleTimeAndElapsedNanos() {
        BackgroundLocation loc = new BackgroundLocation("gps");
        loc.setLocationId(77L);
        loc.setLocationProvider(Config.DISTANCE_FILTER_PROVIDER);
        loc.setLatitude(55.76);
        loc.setLongitude(49.25);
        loc.setTime(1700000000000L);
        loc.setElapsedRealtimeNanos(123456789L);
        loc.setAccuracy(8.5f);

        LocationTask task = new LocationTask(loc) {
            @Override public void onError(String errorMessage) {}
            @Override public void onResult(String value) {}
        };

        Bundle bundle = task.getBundle();
        assertEquals("location", bundle.getString("name"));
        Bundle params = bundle.getBundle("params");
        assertNotNull(params);
        assertEquals(77, params.getInt("id"));
        assertEquals(1700000000000.0, params.getDouble("time"), 0.001);
        assertEquals(123456789.0, params.getDouble("elapsedRealtimeNanos"), 0.001);
        assertEquals(55.76, params.getDouble("latitude"), 0.0001);
    }

    @Test
    public void workerDeliveryPersistsBroadcastsAndRunsHeadlessWhenUiInactive() throws Exception {
        setUiActive(false);
        LocationServiceImpl.persistHeadlessTaskRunner(app, RecordingTaskRunner.class.getName());

        final List<BackgroundLocation> broadcastLocations = new ArrayList<>();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                Bundle extras = intent.getExtras();
                if (extras != null && extras.getInt("action") == LocationServiceImpl.MSG_ON_LOCATION) {
                    extras.setClassLoader(LocationServiceImpl.class.getClassLoader());
                    broadcastLocations.add(extras.getParcelable("payload"));
                }
            }
        };
        LocalBroadcastManager.getInstance(app).registerReceiver(
                receiver, new IntentFilter(LocationServiceImpl.ACTION_BROADCAST));
        try {
            BackgroundLocation loc = new BackgroundLocation("gps");
            loc.setLocationProvider(Config.WORKER_PROVIDER);
            loc.setLatitude(55.75);
            loc.setLongitude(49.12);
            loc.setTime(1700000001000L);
            loc.setAccuracy(12.0f);

            LocationServiceImpl.deliverWorkerLocation(app, loc);
            ((org.robolectric.shadows.ShadowLooper) org.robolectric.shadow.api.Shadow.extract(Looper.getMainLooper())).idle();

            assertNotNull(loc.getLocationId());
            assertTrue(loc.getLocationId() > 0);
            assertEquals(1, broadcastLocations.size());
            assertEquals(loc.getLocationId(), broadcastLocations.get(0).getLocationId());
            assertEquals(1, RecordingTaskRunner.tasks.size());
            Bundle params = RecordingTaskRunner.tasks.get(0).getBundle().getBundle("params");
            assertNotNull(params);
            assertEquals(loc.getLocationId().intValue(), params.getInt("id"));
        } finally {
            LocalBroadcastManager.getInstance(app).unregisterReceiver(receiver);
        }
    }

    @Test
    public void workerDeliverySkipsHeadlessWhenUiIsActive() throws Exception {
        setUiActive(true);
        LocationServiceImpl.persistHeadlessTaskRunner(app, RecordingTaskRunner.class.getName());

        BackgroundLocation loc = new BackgroundLocation("gps");
        loc.setLocationProvider(Config.WORKER_PROVIDER);
        loc.setLatitude(55.75);
        loc.setLongitude(49.12);
        loc.setTime(1700000002000L);

        LocationServiceImpl.deliverWorkerLocation(app, loc);

        assertTrue(RecordingTaskRunner.tasks.isEmpty());
    }

    @Test
    public void configurationDaoHandlesNullBooleanFieldsSafely() throws Exception {
        Config partial = new Config();
        partial.setDistanceFilter(15);
        assertTrue(DAOFactory.createConfigurationDAO(app).persistConfiguration(partial));
        Config loaded = DAOFactory.createConfigurationDAO(app).retrieveConfiguration();
        assertNotNull(loaded);
        assertEquals(Integer.valueOf(15), loaded.getDistanceFilter());
    }
}
