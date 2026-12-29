package com.marianhello.bgloc.service;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class LocationServiceProxyTest {
    private static class RecordingContext extends ContextWrapper {
        final List<Intent> startedServices = new ArrayList<>();

        RecordingContext(Context base) {
            super(base);
        }

        @Override
        public ComponentName startService(Intent service) {
            startedServices.add(service);
            return super.startService(service);
        }
    }

    @Test
    public void registerHeadlessTaskPersistsWithoutStartingStoppedService() {
        Application app = RuntimeEnvironment.getApplication();
        RecordingContext context = new RecordingContext(app);
        LocationServiceProxy proxy = new LocationServiceProxy(context);

        proxy.registerHeadlessTask("com.example.headless.Runner");

        assertEquals("com.example.headless.Runner",
                LocationServiceImpl.getPersistedHeadlessTaskRunner(app));
        assertTrue(context.startedServices.isEmpty());

        proxy.executeProviderCommand(1, 0);
        assertTrue(context.startedServices.isEmpty());
    }

    @Test
    public void stopAfterStartSendsStopIntentEvenBeforeServiceReportsStarted() {
        Application app = RuntimeEnvironment.getApplication();
        RecordingContext context = new RecordingContext(app);
        LocationServiceProxy proxy = new LocationServiceProxy(context);

        proxy.start();
        proxy.stop();

        assertEquals(2, context.startedServices.size());
        assertEquals(CommandId.START,
                LocationServiceIntentBuilder.getCommand(context.startedServices.get(0)).getId());
        assertEquals(CommandId.STOP,
                LocationServiceIntentBuilder.getCommand(context.startedServices.get(1)).getId());
    }
}
