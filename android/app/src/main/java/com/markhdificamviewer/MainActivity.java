
package com.markhdificamviewer;

import android.os.Bundle;
import android.os.Build;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.util.Base64;

import com.getcapacitor.BridgeActivity;

import org.json.JSONObject;

public class MainActivity extends BridgeActivity {

    private static final int LOCAL_NETWORK_REQUEST = 1001;

    private static final String LOCAL_NETWORK_PERMISSION =
            "android.permission.ACCESS_LOCAL_NETWORK";

    private CameraPPPP camera;
    private boolean permissionRequestInProgress = false;
    private boolean cameraStartPending = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            if (getBridge() != null && getBridge().getWebView() != null) {
                getBridge().getWebView().addJavascriptInterface(
                        new NativeCameraBridge(),
                        "CamSkateNative"
                );
            }
        } catch (Exception e) {
            e.printStackTrace();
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

        if (Build.VERSION.SDK_INT < 37 || hasLocalNetworkPermission()) {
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

        if (!hasLocalNetworkPermission()) {
            cameraStartPending = true;
            requestLocalNetworkPermission();
            return;
        }

        if (camera != null) {
            return;
        }

        cameraStartPending = false;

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
                sendVideo(jpeg);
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

        camera.start();
    }

    private void stopCamera() {

        if (camera != null) {
            camera.stop();
            camera = null;
        }

        sendStatus("Camera disconnected.");
    }

    private void sendJavaScriptEvent(String event, String detail) {

        runOnUiThread(() -> {

            if (isFinishing() || isDestroyed()) {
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
                e.printStackTrace();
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

    private void sendVideo(byte[] jpeg) {

        String encoded = Base64.encodeToString(
                jpeg,
                Base64.NO_WRAP
        );

        sendJavaScriptEvent(
                "camSkateFrame",
                JSONObject.quote(encoded)
        );
    }

    public class NativeCameraBridge {

        @JavascriptInterface
        public void start() {
            runOnUiThread(() -> startCamera());
        }

        @JavascriptInterface
        public void stop() {
            runOnUiThread(() -> stopCamera());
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
    public void onDestroy() {

        stopCamera();

        super.onDestroy();
    }
}
