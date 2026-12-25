package de.danoeh.antennapod.ui.screen.access;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.SystemClock;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.event.MessageEvent;
import de.danoeh.antennapod.net.common.access.AccessAuth;
import de.danoeh.antennapod.ui.notifications.NotificationUtils;
import org.greenrobot.eventbus.EventBus;

public class AccessSignInNotifier implements AccessAuth.Listener {
    private static final int NOTIFICATION_ID = 0;
    private static final long MESSAGE_INTERVAL_MS = 15_000;

    private final Context context;
    private long lastMessage = -MESSAGE_INTERVAL_MS;

    public AccessSignInNotifier(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public synchronized void onSignInNeeded(@NonNull String origin) {
        if (EventBus.getDefault().hasSubscriberForEvent(MessageEvent.class)) {
            showMessage(origin);
        } else if (AccessAuth.getInstance().shouldNotify(origin)) {
            showNotification(origin);
        }
    }

    private void showMessage(String origin) {
        if (SystemClock.elapsedRealtime() - lastMessage < MESSAGE_INTERVAL_MS) {
            return;
        }
        lastMessage = SystemClock.elapsedRealtime();
        EventBus.getDefault().post(new MessageEvent(
                context.getString(R.string.access_expired_message, Uri.parse(origin).getAuthority()),
                activity -> activity.startActivity(AccessSignInActivity.createIntent(activity, origin, true)),
                context.getString(R.string.access_sign_in)));
    }

    private void showNotification(String origin) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        PendingIntent signIn = PendingIntent.getActivity(context, origin.hashCode(),
                AccessSignInActivity.createIntent(context, origin, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String text = context.getString(R.string.access_expired_notification, Uri.parse(origin).getAuthority());
        NotificationManagerCompat.from(context).notify(origin, NOTIFICATION_ID,
                new NotificationCompat.Builder(context, NotificationUtils.CHANNEL_ID_USER_ACTION)
                        .setContentTitle(context.getString(R.string.access_expired_title))
                        .setContentText(text)
                        .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                        .setSmallIcon(R.drawable.ic_notification_sync_error)
                        .setContentIntent(signIn)
                        .addAction(0, context.getString(R.string.access_sign_in), signIn)
                        .setAutoCancel(true)
                        .build());
        AccessAuth.getInstance().setNotified(origin);
    }

    static void cancel(@NonNull Context context, @NonNull String origin) {
        NotificationManagerCompat.from(context).cancel(origin, NOTIFICATION_ID);
    }
}
