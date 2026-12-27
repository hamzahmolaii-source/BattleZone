package ir.hamzah.laserbaz;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public class MainActivity extends Activity implements SensorEventListener {
    private SensorManager sensors;
    private Sensor rotation;
    private final float[] matrix = new float[9];
    private long lastSent;
    private Lan lan;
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
        s.setDomStorageEnabled(true);
        lan = new Lan();
        web.addJavascriptInterface(lan, "Net");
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

    /** UDP broadcast between phones on the same Wi-Fi or hotspot. */
    private class Lan {
        private static final int PORT = 47210;
        private final ExecutorService sender = Executors.newSingleThreadExecutor();
        private DatagramSocket socket;
        private WifiManager.MulticastLock lock;

        @JavascriptInterface
        public synchronized void start() {
            if (socket != null) return;
            try {
                lock = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE))
                        .createMulticastLock("laserbaz");
                lock.acquire();
                final DatagramSocket open = new DatagramSocket(null);
                open.setReuseAddress(true);
                open.setBroadcast(true);
                open.bind(new InetSocketAddress(PORT));
                socket = open;
                new Thread(() -> {
                    byte[] buf = new byte[1024];
                    while (!open.isClosed()) {
                        try {
                            DatagramPacket p = new DatagramPacket(buf, buf.length);
                            open.receive(p);
                            String text = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                            runOnUiThread(() -> web.evaluateJavascript(
                                    "window.onNet&&onNet(" + JSONObject.quote(text) + ")", null));
                        } catch (Exception e) {
                            break;
                        }
                    }
                }).start();
            } catch (Exception e) {
                stop();
            }
        }

        @JavascriptInterface
        public void send(String text) {
            final DatagramSocket open = socket;
            if (open == null) return;
            sender.execute(() -> {
                try {
                    byte[] data = text.getBytes(StandardCharsets.UTF_8);
                    for (NetworkInterface net : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                        if (!net.isUp() || net.isLoopback()) continue;
                        for (InterfaceAddress address : net.getInterfaceAddresses()) {
                            InetAddress to = address.getBroadcast();
                            if (to != null) open.send(new DatagramPacket(data, data.length, to, PORT));
                        }
                    }
                } catch (Exception ignored) {
                    // a dropped packet is fine, state is repeated every second
                }
            });
        }

        synchronized void stop() {
            if (socket != null) socket.close();
            socket = null;
            if (lock != null && lock.isHeld()) lock.release();
        }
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
        // columns of the matrix are the phone's right, up and screen-normal axes in world space;
        // with the phone held sideways, the screen's right and up are the phone's other axes
        int turn = getWindowManager().getDefaultDisplay().getRotation();
        float[] right = {matrix[0], matrix[3], matrix[6]};
        float[] up = {matrix[1], matrix[4], matrix[7]};
        if (turn == Surface.ROTATION_90) {
            right = new float[]{matrix[1], matrix[4], matrix[7]};
            up = new float[]{-matrix[0], -matrix[3], -matrix[6]};
        } else if (turn == Surface.ROTATION_270) {
            right = new float[]{-matrix[1], -matrix[4], -matrix[7]};
            up = new float[]{matrix[0], matrix[3], matrix[6]};
        }
        web.evaluateJavascript(String.format(Locale.US,
                "window.setBasis&&setBasis([%f,%f,%f],[%f,%f,%f],[%f,%f,%f])",
                right[0], right[1], right[2], up[0], up[1], up[2],
                -matrix[2], -matrix[5], -matrix[8]), null);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    @Override protected void onPause() { super.onPause(); sensors.unregisterListener(this); web.onPause(); }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        // the whole screen for the game: no status or navigation bar
        if (focus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        if (rotation != null) sensors.registerListener(this, rotation, SensorManager.SENSOR_DELAY_GAME);
    }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); lan.stop(); }
}
