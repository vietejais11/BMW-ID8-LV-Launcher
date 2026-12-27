package lv.id8launcher;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class NotificationMediaService extends NotificationListenerService {
    private static final Map<String, PendingIntent> ACTIONS = new ConcurrentHashMap<>();
    private static final String PREFS = "id8_media";

    public static boolean isAccessEnabled(Context context) {
        ComponentName component = new ComponentName(context, NotificationMediaService.class);
        String enabled = Settings.Secure.getString(
                context.getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(component.flattenToString());
    }

    public static void control(String action) {
        if (action == null) return;
        PendingIntent intent = ACTIONS.get(action);
        if (intent == null) return;
        try {
            intent.send();
        } catch (PendingIntent.CanceledException ignored) {
            ACTIONS.remove(action);
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification notification) {
        Notification posting = notification.getNotification();
        Bundle extras = posting.extras;
        CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = extras.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT);
        if (title == null && text == null) return;

        boolean mediaNotification =
                posting.category == Notification.CATEGORY_TRANSPORT
                        || extras.containsKey(Notification.EXTRA_MEDIA_SESSION);
        if (!mediaNotification
                && title == null
                && posting.actions == null) return;

        ACTIONS.clear();
        Notification.Action[] actions = posting.actions;
        if (actions != null) {
            for (int i = 0; i < actions.length; i++) {
                Notification.Action action = actions[i];
                if (action == null || action.actionIntent == null) continue;
                CharSequence label = action.title == null ? "" : action.title;
                String name = label.toString().toLowerCase(Locale.ROOT);
                if (name.contains("prev") || name.contains("rewind") || name.contains("previous")) {
                    ACTIONS.put("prev", action.actionIntent);
                } else if (name.contains("next") || name.contains("forward")) {
                    ACTIONS.put("next", action.actionIntent);
                } else if (name.contains("pause") || name.contains("stop")) {
                    ACTIONS.put("pause", action.actionIntent);
                    ACTIONS.put("play", action.actionIntent);
                } else if (name.contains("play")) {
                    ACTIONS.put("play", action.actionIntent);
                }
            }
        }
        if (ACTIONS.size() == 1) {
            Notification.Action[] fallbackActions = posting.actions;
            if (fallbackActions != null) {
                for (Notification.Action action : fallbackActions) {
                    if (action != null && action.actionIntent != null) {
                        ACTIONS.putIfAbsent("play", action.actionIntent);
                    }
                }
            }
        }

        Bitmap art = extras.getParcelable(Notification.EXTRA_LARGE_ICON);
        if (art == null) art = extras.getParcelable(Notification.EXTRA_LARGE_ICON_BIG);
        String artData = bitmapToDataUri(art);
        boolean playing = ACTIONS.containsKey("pause");

        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit()
                .putBoolean("active", true)
                .putBoolean("playing", playing)
                .putString("title", title == null ? "" : title.toString())
                .putString("artist", text == null ? "" : text.toString())
                .putString("album", subText == null ? "" : subText.toString())
                .putString("packageName", notification.getPackageName())
                .putString("art", artData)
                .apply();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification notification) {
        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String packageName = prefs.getString("packageName", "");
        if (notification.getPackageName().equals(packageName)) {
            prefs.edit()
                    .putBoolean("active", false)
                    .putBoolean("playing", false)
                    .putString("title", "")
                    .putString("artist", "")
                    .putString("album", "")
                    .putString("art", "")
                    .apply();
            ACTIONS.clear();
        }
    }

    private String bitmapToDataUri(Bitmap bitmap) {
        if (bitmap == null) return "";
        try {
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 280, 280, true);
            ByteArrayOutputStream stream = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, stream);
            if (scaled != bitmap) scaled.recycle();
            return "data:image/jpeg;base64,"
                    + Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP);
        } catch (Exception ignored) {
            return "";
        }
    }
}
