
const streamUrl = document.getElementById("streamUrl");
const connectBtn = document.getElementById("connectBtn");
const disconnectBtn = document.getElementById("disconnectBtn");
const captureBtn = document.getElementById("captureBtn");
const fullscreenBtn = document.getElementById("fullscreenBtn");

const cameraImage = document.getElementById("cameraImage");
const cameraVideo = document.getElementById("cameraVideo");
const placeholder = document.getElementById("placeholder");
const liveStatus = document.getElementById("liveStatus");

const resolution = document.getElementById("resolution");
const connectionTime = document.getElementById("connectionTime");
const photoGallery = document.getElementById("photoGallery");
const photoCount = document.getElementById("photoCount");

let connected = false;
let photos = [];
let connectionStarted = 0;

function setStatus(message, color) {
  liveStatus.textContent = "● " + message;
  liveStatus.style.color = color;
}

function showConnected(width, height) {
  connected = true;

  placeholder.style.display = "none";
  captureBtn.disabled = false;
  disconnectBtn.disabled = false;
  connectBtn.disabled = true;

  resolution.textContent = `Resolution: ${width} × ${height}`;
  connectionStarted = Date.now();

  setStatus("CONNECTED", "#4ade80");
  connectionTime.textContent = "Live feed active";
}

function connectCamera() {
  const url = streamUrl.value.trim();

  if (!url) {
    alert("Enter a camera stream address first.");
    return;
  }

  disconnectCamera();

  placeholder.style.display = "grid";
  placeholder.innerHTML = "<h2>Connecting...</h2><p>Waiting for camera feed.</p>";

  setStatus("CONNECTING", "#facc15");

  const isVideo = /\.(mp4|webm)(\?.*)?$/i.test(url);

  if (isVideo) {
    cameraImage.style.display = "none";

    cameraVideo.onloadedmetadata = () => {
      cameraVideo.style.display = "block";
      showConnected(
        cameraVideo.videoWidth,
        cameraVideo.videoHeight
      );
      cameraVideo.play().catch(() => {});
    };

    cameraVideo.onerror = connectionFailed;
    cameraVideo.src = url;
    cameraVideo.load();

  } else {
    cameraVideo.pause();
    cameraVideo.removeAttribute("src");
    cameraVideo.style.display = "none";

    cameraImage.onload = () => {
      cameraImage.style.display = "block";
      showConnected(
        cameraImage.naturalWidth,
        cameraImage.naturalHeight
      );
    };

    cameraImage.onerror = connectionFailed;
    cameraImage.src = url;
  }
}

function connectionFailed() {
  connected = false;

  cameraImage.style.display = "none";
  cameraVideo.style.display = "none";

  placeholder.style.display = "grid";
  placeholder.innerHTML =
    "<h2>Connection failed</h2>" +
    "<p>Check the camera address and stream compatibility.</p>";

  captureBtn.disabled = true;
  disconnectBtn.disabled = true;
  connectBtn.disabled = false;

  setStatus("CONNECTION FAILED", "#f87171");
  resolution.textContent = "Resolution: --";
  connectionTime.textContent = "Not connected";
}

function disconnectCamera() {
  connected = false;

  cameraImage.onload = null;
  cameraImage.onerror = null;
  cameraImage.removeAttribute("src");
  cameraImage.style.display = "none";

  cameraVideo.pause();
  cameraVideo.removeAttribute("src");
  cameraVideo.load();
  cameraVideo.style.display = "none";

  placeholder.style.display = "grid";
  placeholder.innerHTML =
    "<div class='camera-icon'>▣</div>" +
    "<h2>Camera not connected</h2>" +
    "<p>Connect to your camera to view the live feed.</p>";

  captureBtn.disabled = true;
  disconnectBtn.disabled = true;
  connectBtn.disabled = false;

  resolution.textContent = "Resolution: --";
  connectionTime.textContent = "Waiting for connection";

  setStatus("DISCONNECTED", "#f87171");
}

function capturePhoto() {
  if (!connected) return;

  const source = cameraVideo.style.display === "block"
    ? cameraVideo
    : cameraImage;

  const width = source.videoWidth || source.naturalWidth;
  const height = source.videoHeight || source.naturalHeight;

  if (!width || !height) {
    alert("No camera frame is available.");
    return;
  }

  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;

  const context = canvas.getContext("2d");
  context.drawImage(source, 0, 0, width, height);

  canvas.toBlob(blob => {
    if (!blob) {
      alert("Could not capture image. The stream may have CORS restrictions.");
      return;
    }

    const imageUrl = URL.createObjectURL(blob);
    const stamp = new Date().toISOString()
      .replace(/[:.]/g, "-");

    const link = document.createElement("a");
    link.href = imageUrl;
    link.download = "HDWiFiCam-" + stamp + ".jpg";
    link.click();

    const image = document.createElement("img");
    image.src = imageUrl;
    image.alt = "Captured photo";

    photoGallery.querySelector(".empty")?.remove();
    photoGallery.prepend(image);

    photos.push(imageUrl);
    photoCount.textContent = photos.length + " photos";
  }, "image/jpeg", 0.92);
}

async function toggleFullscreen() {
  try {
    const screen = document.querySelector(".viewer");

    if (!document.fullscreenElement) {
      await screen.requestFullscreen();
    } else {
      await document.exitFullscreen();
    }
  } catch (error) {
    alert("Fullscreen is not supported on this device.");
  }
}

connectBtn.addEventListener("click", connectCamera);
disconnectBtn.addEventListener("click", disconnectCamera);
captureBtn.addEventListener("click", capturePhoto);
fullscreenBtn.addEventListener("click", toggleFullscreen);

streamUrl.addEventListener("keydown", event => {
  if (event.key === "Enter") connectCamera();
});

disconnectCamera();