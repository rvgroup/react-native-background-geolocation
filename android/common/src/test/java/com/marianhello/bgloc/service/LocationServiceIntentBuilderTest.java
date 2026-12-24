package com.marianhello.bgloc.service;

import android.app.Application;
import android.content.Intent;
import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 30)
public class LocationServiceIntentBuilderTest {
    @Test
    public void notificationStopIntentCarriesStopCommand() {
        Application app = RuntimeEnvironment.getApplication();
        Intent intent = LocationServiceIntentBuilder.createStopIntent(app);

        assertTrue(LocationServiceIntentBuilder.containsCommand(intent));
        assertEquals(CommandId.STOP, LocationServiceIntentBuilder.getCommand(intent).getId());
    }

    @Test
    public void providerCommandRoundTripsArguments() {
        Application app = RuntimeEnvironment.getApplication();
        Bundle args = new Bundle();
        args.putInt(LocationServiceImpl.EXTRA_PROVIDER_COMMAND, 1);
        args.putInt(LocationServiceImpl.EXTRA_PROVIDER_ARGUMENT, 0);

        Intent intent = LocationServiceIntentBuilder.getInstance(app)
                .setCommand(CommandId.PROVIDER_COMMAND, args)
                .build();

        LocationServiceIntentBuilder.Command command = LocationServiceIntentBuilder.getCommand(intent);
        assertEquals(CommandId.PROVIDER_COMMAND, command.getId());
        assertTrue(command.getArgument() instanceof Bundle);
        Bundle restored = (Bundle) command.getArgument();
        assertEquals(1, restored.getInt(LocationServiceImpl.EXTRA_PROVIDER_COMMAND));
        assertEquals(0, restored.getInt(LocationServiceImpl.EXTRA_PROVIDER_ARGUMENT));
    }
}
