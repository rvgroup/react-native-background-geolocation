package com.marianhello.bgloc.service;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;

import com.marianhello.bgloc.Config;
import com.marianhello.bgloc.data.DAOFactory;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 30)
public class LocationServiceWatchdogTest {
    private static class RecordingContext extends ContextWrapper {
        final List<Intent> startedServices = new ArrayList<>();

        RecordingContext(Context base) {
            super(base);
        }

        @Override
        public ComponentName startService(Intent service) {
            startedServices.add(service);
            return service.getComponent();
        }

        @Override
        public ComponentName startForegroundService(Intent service) {
            startedServices.add(service);
            return service.getComponent();
        }
    }

    private Application app;

    @Before
    public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        Config config = Config.getDefault();
        config.setIsStarted(false);
        DAOFactory.createConfigurationDAO(app).persistConfiguration(config);
    }

    @Test
    public void restartsServiceWhenPersistedTrackingIsActive() throws Exception {
        Config config = Config.getDefault();
        config.setIsStarted(true);
        DAOFactory.createConfigurationDAO(app).persistConfiguration(config);

        RecordingContext context = new RecordingContext(app);
        assertTrue(LocationServiceWatchdog.tryRestart(context));
        assertEquals(1, context.startedServices.size());
        assertEquals(CommandId.START_FOREGROUND_SERVICE,
                LocationServiceIntentBuilder.getCommand(context.startedServices.get(0)).getId());
    }

    @Test
    public void doesNotRestartServiceWhenTrackingIsStopped() {
        RecordingContext context = new RecordingContext(app);
        assertFalse(LocationServiceWatchdog.tryRestart(context));
        assertTrue(context.startedServices.isEmpty());
    }
}
