package com.markhdificamviewer;

import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.util.Base64;
import android.util.Log;

import com.getcapacitor.BridgeActivity;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class MainActivity extends BridgeActivity {

    private static final String TAG = "CamSkate";
    private static final int LOCAL_NETWORK_REQUEST = 1001;

    private static final String LOCAL_NETWORK_PERMISSION =
            "android.permission.ACCESS_LOCAL_NETWORK";

    // Limit incoming JPEG frames to 2 MB.
    private static final int MAX_FRAME_SIZE = 2 * 1024 * 1024;

    // Display at most 10 frames per second.
    private static final long FRAME_INTERVAL_MS = 100;

    private CameraPPPP camera;

    private boolean permissionRequestInProgress = false;
    private boolean cameraStartPending = false;

    private final Handler mainHandler =
            new Handler(Looper.getMainLooper());

    // Keep only the newest frame instead of queuing every frame.
    private final AtomicReference<byte[]> latestFrame =
            new AtomicReference<>(null);

    private final AtomicBoolean frameWorkerRunning =
            new AtomicBoolean(false);

    // Base64 conversion happens away from the Android UI thread.
    private final ExecutorService frameExecutor =
            Executors.newSingleThreadExecutor();

    private volatile boolean activityDestroyed = false;

    private long lastFrameSentTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            if (getBridge() != null
                    && getBridge().getWebView() != null) {

                getBridge().getWebView().addJavascriptInterface(
                        new NativeCameraBridge(),
                        "CamSkateNative"
                );
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to initialize camera bridge", e);
        }

        requestLocalNetworkPermission();
    }

    private boolean hasLocalNetworkPermission() {

        if (Build.VERSION.SDK_INT < 37) {
            return true;
        }

        return checkSelfPermission(LOCAL_NETWORK_PERMISSION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestLocalNetworkPermission() {

        if (Build.VERSION.SDK_INT < 37
                || hasLocalNetworkPermission()) {
            return;
        }

        if (!permissionRequestInProgress) {
            permissionRequestInProgress = true;

            requestPermissions(
                    new String[]{LOCAL_NETWORK_PERMISSION},
                    LOCAL_NETWORK_REQUEST
            );
        }
    }

    private void startCamera() {

        if (activityDestroyed) {
            return;
        }

        if (!hasLocalNetworkPermission()) {
            cameraStartPending = true;
            requestLocalNetworkPermission();
            return;
        }

        if (camera != null) {
            return;
        }

        cameraStartPending = false;
        latestFrame.set(null);
        lastFrameSentTime = 0;

        camera = new CameraPPPP(new CameraPPPP.Listener() {

            @Override
            public void onStatus(String status) {
                sendStatus(status);
            }

            @Override
            public void onConnected(String address, int port) {
                sendConnection(address, port);
            }

            @Override
            public void onVideoFrame(byte[] jpeg) {
                receiveVideoFrame(jpeg);
            }

            @Override
            public void onCommand(String response) {
                sendCommandResponse(response);
            }

            @Override
            public void onError(String error) {
                sendStatus("Error: " + error);
            }
        });

        sendStatus("Starting camera connection...");
        camera.start();
    }

    private void receiveVideoFrame(byte[] jpeg) {

        if (activityDestroyed || jpeg == null) {
            return;
        }

        if (jpeg.length == 0 || jpeg.length > MAX_FRAME_SIZE) {
            Log.w(TAG, "Dropped invalid or oversized camera frame.");
            return;
        }

        // Replacing this value discards any older frame waiting to display.
        latestFrame.set(jpeg);

        startFrameWorker();
    }

    private void startFrameWorker() {

        if (activityDestroyed) {
            return;
        }

        if (!frameWorkerRunning.compareAndSet(false, true)) {
            return;
        }

        try {
            frameExecutor.execute(() -> {

                try {
                    processLatestFrames();
                } catch (Exception e) {
                    Log.e(TAG, "Video frame processing error", e);
                } finally {
                    frameWorkerRunning.set(false);

                    // Handle a frame that arrived while the worker was ending.
                    if (latestFrame.get() != null
                            && !activityDestroyed) {
                        startFrameWorker();
                    }
                }
            });

        } catch (Exception e) {
            frameWorkerRunning.set(false);
            Log.e(TAG, "Unable to start frame worker", e);
        }
    }

    private void processLatestFrames() {

        while (!activityDestroyed) {

            byte[] jpeg = latestFrame.getAndSet(null);

            if (jpeg == null) {
                return;
            }

            if (jpeg.length == 0 || jpeg.length > MAX_FRAME_SIZE) {
                continue;
            }

            long now = android.os.SystemClock.elapsedRealtime();

            // Drop frames that arrive too quickly.
            if (now - lastFrameSentTime < FRAME_INTERVAL_MS) {
                continue;
            }

            lastFrameSentTime = now;

            String encoded = Base64.encodeToString(
                    jpeg,
                    Base64.NO_WRAP
            );

            if (activityDestroyed) {
                return;
            }

            sendVideoToWebView(encoded);
        }
    }

    private void sendVideoToWebView(String encoded) {

        mainHandler.post(() -> {

            if (activityDestroyed
                    || isFinishing()
                    || isDestroyed()) {
                return;
            }

            if (getBridge() == null) {
                return;
            }

            WebView webView = getBridge().getWebView();

            if (webView == null) {
                return;
            }

            try {
                String javascript =
                        "window.dispatchEvent(new CustomEvent("
                        + JSONObject.quote("camSkateFrame")
                        + ",{detail:"
                        + JSONObject.quote(encoded)
                        + "}));";

                webView.evaluateJavascript(javascript, null);

            } catch (Exception e) {
                Log.e(TAG, "Unable to display camera frame", e);
            }
        });
    }

    private void stopCamera() {

        latestFrame.set(null);

        if (camera != null) {
            camera.stop();
            camera = null;
        }

        sendStatus("Camera disconnected.");
    }

    private void sendJavaScriptEvent(String event, String detail) {

        mainHandler.post(() -> {

            if (activityDestroyed
                    || isFinishing()
                    || isDestroyed()) {
                return;
            }

            if (getBridge() == null) {
                return;
            }

            WebView webView = getBridge().getWebView();

            if (webView == null) {
                return;
            }

            String javascript =
                    "window.dispatchEvent(new CustomEvent("
                    + JSONObject.quote(event)
                    + ",{detail:"
                    + detail
                    + "}));";

            try {
                webView.evaluateJavascript(javascript, null);
            } catch (Exception e) {
                Log.e(TAG, "JavaScript event error", e);
            }
        });
    }

    private void sendStatus(String status) {

        sendJavaScriptEvent(
                "camSkateStatus",
                JSONObject.quote(status)
        );
    }

    private void sendConnection(String address, int port) {

        try {
            JSONObject data = new JSONObject();

            data.put("address", address);
            data.put("port", port);

            sendJavaScriptEvent(
                    "camSkateConnected",
                    data.toString()
            );

        } catch (Exception e) {
            sendStatus("Connection event error.");
        }
    }

    private void sendCommandResponse(String response) {

        sendJavaScriptEvent(
                "camSkateCommand",
                JSONObject.quote(response)
        );
    }

    public class NativeCameraBridge {

        @JavascriptInterface
        public void start() {
            mainHandler.post(() -> startCamera());
        }

        @JavascriptInterface
        public void stop() {
            mainHandler.post(() -> stopCamera());
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode == LOCAL_NETWORK_REQUEST) {

            permissionRequestInProgress = false;

            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {

                sendStatus("Local network access granted.");

                if (cameraStartPending) {
                    startCamera();
                }

            } else {

                cameraStartPending = false;

                sendStatus(
                        "Local network permission denied. "
                        + "Camera connection unavailable."
                );
            }
        }
    }

    @Override
    protected void onDestroy() {

        activityDestroyed = true;

        latestFrame.set(null);

        mainHandler.removeCallbacksAndMessages(null);

        if (camera != null) {
            camera.stop();
            camera = null;
        }

        frameExecutor.shutdownNow();

        super.onDestroy();
    }
}
