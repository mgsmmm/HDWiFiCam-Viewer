
const cameraFeed = document.getElementById("cameraFeed");
const emptyState = document.getElementById("emptyState");
const connectionDot = document.getElementById("connectionDot");
const connectionText = document.getElementById("connectionText");
const previewStatus = document.getElementById("previewStatus");
const notice = document.getElementById("notice");

const recordButton = document.getElementById("recordButton");
const galleryButton = document.getElementById("galleryButton");

let cameraStarted = false;
let frameReceived = false;

function showNotice(message) {
    notice.textContent = message;
}

function updateStatus(message) {
    connectionText.textContent = message;

    const connected = message === "Camera connected";

    connectionDot.classList.toggle("connected", connected);

    if (!connected && !frameReceived) {
        previewStatus.textContent = message;
    }
}

window.addEventListener("camSkateStatus", (event) => {
    const message = event.detail;

    if (message.includes("Searching")) {
        updateStatus("Searching...");
        showNotice("Looking for your camera...");
    } else if (message.includes("Error")) {
        updateStatus("Connection error");
        showNotice(message);
    } else if (message.includes("permission denied")) {
        updateStatus("Permission denied");
        showNotice(message);
    } else if (message.includes("disconnected")) {
        updateStatus("Not connected");
        showNotice(message);
    } else {
        showNotice(message);
    }
});

window.addEventListener("camSkateConnected", (event) => {
    updateStatus("Camera connected");
    previewStatus.textContent = "Camera found";
    showNotice("Camera found. Waiting for video...");
});

window.addEventListener("camSkateFrame", (event) => {
    const base64 = event.detail;

    if (!base64) return;

    cameraFeed.src = "data:image/jpeg;base64," + base64;
    cameraFeed.style.display = "block";

    emptyState.style.display = "none";

    frameReceived = true;

    connectionText.textContent = "Camera connected";
    connectionDot.classList.add("connected");

    previewStatus.textContent = "Live video";
    showNotice("Live camera feed received.");
});

window.addEventListener("camSkateCommand", (event) => {
    console.log("Camera response:", event.detail);
});

cameraFeed.addEventListener("error", () => {
    console.log("Unable to display camera frame.");
});

recordButton.addEventListener("click", () => {
    showNotice(
        "Camera recording commands are not integrated yet. No recording was started."
    );
});

galleryButton.addEventListener("click", () => {
    showNotice(
        "MicroSD Gallery commands are not integrated yet. No files were accessed."
    );
});

function startCamera() {
    if (cameraStarted) return;

    if (!window.CamSkateNative) {
        updateStatus("Native bridge unavailable");
        showNotice("Please open Cam Skate using the installed Android app.");
        return;
    }

    cameraStarted = true;

    updateStatus("Searching...");
    showNotice("Connecting to your camera...");

    window.CamSkateNative.start();
}

document.addEventListener("DOMContentLoaded", startCamera);

// Capacitor may load this script after DOMContentLoaded.
if (document.readyState !== "loading") {
    startCamera();
}

window.addEventListener("online", () => {
    showNotice("Network available. Camera connection may need restarting.");
});