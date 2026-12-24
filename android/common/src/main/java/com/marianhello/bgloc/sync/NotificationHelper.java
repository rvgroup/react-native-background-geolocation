package com.marianhello.bgloc.sync;

import static androidx.core.app.NotificationCompat.PRIORITY_LOW;
import static com.marianhello.utils.SystemUtils.getIntentFlag;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;

import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.marianhello.bgloc.ResourceResolver;
import com.marianhello.bgloc.service.LocationServiceIntentBuilder;
import com.marianhello.logging.LoggerManager;

public class NotificationHelper {
    public static final String SERVICE_CHANNEL_ID = "bglocservice";
    // https://github.com/nishkarsh/android-permissions/blob/master/src/main/java/com/intentfilter/androidpermissions/services/NotificationService.java#L15
    public static final String ANDROID_PERMISSIONS_CHANNEL_ID = "android-permissions";

    public static final String SYNC_CHANNEL_ID = "syncservice";
    public static final String SYNC_CHANNEL_NAME = "Sync Service";
    public static final String SYNC_CHANNEL_DESCRIPTION = "Shows sync progress";

    public static final String NOTIFICATION_STOP_RESOURCE = "mauron85_bgloc_notification_stop";

    public static class NotificationFactory {
        private final Context mContext;
        private final ResourceResolver mResolver;

        private final org.slf4j.Logger logger;

        public NotificationFactory(Context context) {
            mContext = context;
            mResolver = ResourceResolver.newInstance(context);
            logger = LoggerManager.getLogger(NotificationFactory.class);
        }

        private int parseNotificationIconColor(String color) {
            int iconColor = 0;
            if (color != null) {
                try {
                    iconColor = Color.parseColor(color);
                } catch (IllegalArgumentException e) {
                    logger.error("Couldn't parse color from android options");
                }
            }
            return iconColor;
        }

        public Notification getNotification(String title, String text, String largeIcon, String smallIcon, String color) {
            Context appContext = mContext.getApplicationContext();

            NotificationCompat.Builder builder =
                    new NotificationCompat.Builder(mContext, NotificationHelper.SERVICE_CHANNEL_ID);

            builder.setContentTitle(title)
                    .setContentText(text)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setPriority(PRIORITY_LOW)
                    .setCategory(Notification.CATEGORY_SERVICE)
                    .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE);

            if (smallIcon != null && !smallIcon.isEmpty()) {
                int smallIconRes = mResolver.getDrawable(smallIcon);
                if (smallIconRes != 0) {
                    builder.setSmallIcon(smallIconRes);
                } else {
                    logger.warn("Small notification icon not found: {}", smallIcon);
                    builder.setSmallIcon(android.R.drawable.ic_menu_mylocation);
                }
            } else {
                builder.setSmallIcon(android.R.drawable.ic_menu_mylocation);
            }

            if (largeIcon != null && !largeIcon.isEmpty()) {
                int largeIconRes = mResolver.getDrawable(largeIcon);
                if (largeIconRes != 0) {
                    Bitmap bitmap = BitmapFactory.decodeResource(
                            appContext.getResources(), largeIconRes);
                    if (bitmap != null) {
                        builder.setLargeIcon(bitmap);
                    }
                } else {
                    logger.warn("Large notification icon not found: {}", largeIcon);
                }
            }

            if (color != null && !color.isEmpty()) {
                builder.setColor(parseNotificationIconColor(color));
            }

            // Add an onclick handler to the notification
            String packageName = appContext.getPackageName();
            Intent launchIntent = appContext.getPackageManager().getLaunchIntentForPackage(packageName);
            if (launchIntent != null) {
                // NOTICE: testing apps might not have registered launch intent
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                PendingIntent contentIntent = PendingIntent.getActivity(
                        appContext, 0, launchIntent, getIntentFlag(PendingIntent.FLAG_UPDATE_CURRENT));
                builder.setContentIntent(contentIntent);
            }

            // Let the user stop tracking from the mandatory foreground notification.
            Intent stopIntent = LocationServiceIntentBuilder.createStopIntent(appContext)
                    .setPackage(packageName);
            PendingIntent stopPendingIntent = PendingIntent.getService(
                    appContext, 1, stopIntent, getIntentFlag(PendingIntent.FLAG_UPDATE_CURRENT));
            String stopLabel;
            try {
                stopLabel = mResolver.getString(NOTIFICATION_STOP_RESOURCE);
            } catch (android.content.res.Resources.NotFoundException e) {
                stopLabel = "Stop";
            }
            builder.addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    stopLabel,
                    stopPendingIntent);

            Notification notification = builder.build();
            notification.flags |= Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE;

            return notification;
        }
    }

    public static void registerAllChannels(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            String appName = ResourceResolver.newInstance(context).getString("app_name");
            NotificationManager notificationManager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            notificationManager.createNotificationChannel(createServiceChannel(appName));
            notificationManager.createNotificationChannel(createSyncChannel());
            notificationManager.createNotificationChannel(createAndroidPermissionsChannel(appName));
        }
    }

    public static void registerServiceChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            String appName = ResourceResolver.newInstance(context).getString("app_name");
            NotificationManager notificationManager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            notificationManager.createNotificationChannel(createServiceChannel(appName));
        }
    }

    public static void registerSyncChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager notificationManager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            notificationManager.createNotificationChannel(createSyncChannel());
        }
    }

    public static boolean areNotificationsEnabled(Context context) {
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    public static NotificationChannel createServiceChannel(CharSequence name) {
        NotificationChannel channel = new NotificationChannel(
                SERVICE_CHANNEL_ID, name, NotificationManager.IMPORTANCE_LOW);
        channel.enableVibration(false);
        channel.enableLights(false);
        channel.setShowBadge(false);
        channel.setSound(null, null);
        return channel;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    public static NotificationChannel createSyncChannel() {
        NotificationChannel channel = new NotificationChannel(
                SYNC_CHANNEL_ID, SYNC_CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(SYNC_CHANNEL_DESCRIPTION);
        channel.enableVibration(false);
        channel.enableLights(false);
        channel.setShowBadge(false);
        channel.setSound(null, null);
        return channel;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    public static NotificationChannel createAndroidPermissionsChannel(CharSequence name) {
        NotificationChannel channel = new NotificationChannel(
                ANDROID_PERMISSIONS_CHANNEL_ID, name, NotificationManager.IMPORTANCE_HIGH);
        channel.enableVibration(false);
        return channel;
    }
}
