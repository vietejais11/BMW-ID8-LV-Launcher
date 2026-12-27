package lv.id8launcher;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import android.app.PendingIntent;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class MainActivity extends AppCompatActivity {
    private static final int LOCATION_PERMISSION_REQUEST = 41;
    private WebView webView;
    private GeolocationPermissions.Callback pendingLocationCallback;
    private String pendingLocationOrigin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setImmersiveMode();

        webView = new WebView(this);
        webView.setBackgroundColor(0xFF080D14);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setGeolocationEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        webView.addJavascriptInterface(new AndroidBridge(), "Android");
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(
                    String origin, GeolocationPermissions.Callback callback) {
                if (hasLocationPermission()) {
                    callback.invoke(origin, true, false);
                    return;
                }
                pendingLocationOrigin = origin;
                pendingLocationCallback = callback;
                requestPermissions(
                        new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION},
                        LOCATION_PERMISSION_REQUEST);
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST && pendingLocationCallback != null) {
            pendingLocationCallback.invoke(
                    pendingLocationOrigin, hasLocationPermission(), false);
            pendingLocationCallback = null;
            pendingLocationOrigin = null;
        }
    }

    private void setImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            setImmersiveMode();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && webView != null) {
            String action = null;
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_TAB:
                    action = "next";
                    break;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_UP:
                    action = "prev";
                    break;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                    action = "select";
                    break;
                case KeyEvent.KEYCODE_BACK:
                    action = "back";
                    break;
                default:
                    break;
            }
            if (action != null) {
                sendKnobAction(action);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void sendKnobAction(String action) {
        webView.evaluateJavascript(
                "window.onKnob && window.onKnob('" + action + "')", null);
    }

    @Override
    public void onBackPressed() {
        if (webView != null) {
            sendKnobAction("back");
        }
    }

    private final class AndroidBridge {
        @JavascriptInterface
        public void launchApp(String packageName) {
            runOnUiThread(() -> {
                if (packageName == null || packageName.trim().isEmpty()) {
                    Toast.makeText(MainActivity.this, "App package is missing",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    Intent launchIntent = getPackageManager().getLaunchIntentForPackage(packageName);
                    if (launchIntent == null) {
                        Toast.makeText(MainActivity.this, "App is not installed",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launchIntent);
                } catch (ActivityNotFoundException exception) {
                    Toast.makeText(MainActivity.this, "Unable to open app",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void showToast(String message) {
            runOnUiThread(() -> Toast.makeText(
                    MainActivity.this, message == null ? "" : message,
                    Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public String getNowPlaying() {
            SharedPreferences media = getSharedPreferences("id8_media", MODE_PRIVATE);
            JSONObject result = new JSONObject();
            try {
                result.put("enabled", NotificationMediaService.isAccessEnabled(MainActivity.this));
                result.put("active", media.getBoolean("active", false));
                result.put("title", media.getString("title", ""));
                result.put("artist", media.getString("artist", ""));
                result.put("album", media.getString("album", ""));
                result.put("packageName", media.getString("packageName", ""));
                result.put("art", media.getString("art", ""));
                result.put("playing", media.getBoolean("playing", false));
            } catch (JSONException exception) {
                Log.w("ID8Launcher", "Could not serialize media state", exception);
            }
            return result.toString();
        }

        @JavascriptInterface
        public void mediaControl(String action) {
            NotificationMediaService.control(action);
        }

        @JavascriptInterface
        public void openMediaAccessSettings() {
            runOnUiThread(() -> {
                Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            });
        }

        @JavascriptInterface
        public String getInstalledApps() {
            JSONArray apps = new JSONArray();
            PackageManager packageManager = getPackageManager();
            List<PackageInfo> installedPackages = packageManager.getInstalledPackages(
                    PackageManager.GET_META_DATA);
            List<PackageInfo> launchablePackages = new ArrayList<>();
            for (PackageInfo packageInfo : installedPackages) {
                if (!getPackageName().equals(packageInfo.packageName)
                        && packageManager.getLaunchIntentForPackage(packageInfo.packageName) != null) {
                    launchablePackages.add(packageInfo);
                }
            }
            Collections.sort(launchablePackages, Comparator.comparing(
                    (PackageInfo packageInfo) -> packageInfo.applicationInfo.loadLabel(packageManager)
                            .toString().toLowerCase()));

            for (PackageInfo packageInfo : launchablePackages) {
                ApplicationInfo appInfo = packageInfo.applicationInfo;
                JSONObject app = new JSONObject();
                try {
                    app.put("packageName", packageInfo.packageName);
                    app.put("label", appInfo.loadLabel(packageManager).toString());
                    app.put("system", (appInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0);
                    app.put("icon", iconDataUri(appInfo.loadIcon(packageManager)));
                    apps.put(app);
                } catch (JSONException exception) {
                    Log.w("ID8Launcher", "Could not serialize app " + packageInfo.packageName,
                            exception);
                }
            }
            return apps.toString();
        }

        private String iconDataUri(Drawable drawable) {
            int size = 96;
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, size, size);
            drawable.draw(canvas);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
            bitmap.recycle();
            return "data:image/png;base64,"
                    + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
        }
    }
}
