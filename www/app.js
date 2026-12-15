// Cam Skate UI shell.
// Live video, remote recording, and SD-card browsing require the camera's
// verified PPPP commands. This file intentionally does not fake those actions.
const recordButton = document.getElementById("recordButton");
const galleryButton = document.getElementById("galleryButton");
const notice = document.getElementById("notice");

recordButton.addEventListener("click", () => {
  notice.textContent = "Recording control is not connected to the camera yet.";
});

galleryButton.addEventListener("click", () => {
  notice.textContent = "MicroSD Gallery will be available after SD-card commands are integrated.";
});
