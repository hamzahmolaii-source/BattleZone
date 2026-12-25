package ir.hamzah.laserbaz;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Locale;

public class MainActivity extends Activity implements SensorEventListener {
    private SensorManager sensors;
    private Sensor rotation;
    private final float[] matrix = new float[9];
    private long lastSent;
    private WebView web;
    private PermissionRequest pending;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    request.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                } else {
                    pending = request;
                    requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
                }
            }
        });
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        // game rotation vector ignores the compass, so indoor metal does not make drones drift
        for (int type : new int[]{Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR,
                Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR}) {
            if (rotation == null) rotation = sensors.getDefaultSensor(type);
        }
        // an https base URL gives the page a secure context, which camera and motion sensors need
        web.loadDataWithBaseURL("https://laserbaz.invalid/", page(), "text/html", "utf-8", null);
    }

    private String page() {
        try (InputStream in = getAssets().open("index.html")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "error";
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (pending == null) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            pending.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
        } else {
            pending.deny();
        }
        pending = null;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.timestamp - lastSent < 16_000_000L) return;
        lastSent = event.timestamp;
        float[] v = new float[Math.min(4, event.values.length)];
        System.arraycopy(event.values, 0, v, 0, v.length);
        SensorManager.getRotationMatrixFromVector(matrix, v);
        // columns of the matrix are the phone's right, up and screen-normal axes in world space
        web.evaluateJavascript(String.format(Locale.US,
                "window.setBasis&&setBasis([%f,%f,%f],[%f,%f,%f],[%f,%f,%f])",
                matrix[0], matrix[3], matrix[6], matrix[1], matrix[4], matrix[7],
                -matrix[2], -matrix[5], -matrix[8]), null);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    @Override protected void onPause() { super.onPause(); sensors.unregisterListener(this); web.onPause(); }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        if (rotation != null) sensors.registerListener(this, rotation, SensorManager.SENSOR_DELAY_GAME);
    }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
}
