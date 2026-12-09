# PostureGuard — Camera Module Documentation

## 1. Overview
The `camera.py` module encapsulates webcam stream handling using OpenCV (`cv2.VideoCapture`). It provides:
- Automatic frame mirroring (`cv2.flip(frame, 1)`) for natural intuitive feedback.
- Exponential-smoothed FPS tracking.
- Explicit device index selection (`camera_index=0` for integrated webcams, `camera_index=1` for external USB webcams).
- Safe exception handling (`CameraNotFoundError`, `CameraPermissionError`).
- Deterministic resource deallocation (`release()` and context manager support).
- Synthetic test frame mode (`mock_mode=True`) for headless CI and automated test suites.

## 2. Usage Instructions

### Running on your local machine:
```bash
# 1. Activate your Python environment
source .venv/bin/activate  # Or .venv\Scripts\activate on Windows

# 2. Run the webcam preview
python computer_vision/main.py
```

### Options:
- `--camera-index 1`: Select an external USB camera.
- `--width 1280 --height 720`: Set HD resolution.
- `--no-mirror`: Disable mirror effect.
- `--mock`: Test without physical camera.
- `--max-frames 100`: Automatically exit after 100 frames.

## 3. Keyboard Shortcuts:
- **`q`** or **`ESC`**: Safely exit and release webcam.

## 4. Troubleshooting:
| Issue | Cause | Solution |
| :--- | :--- | :--- |
| `CameraNotFoundError` | Camera index is wrong or locked | Ensure no other app (Zoom, Teams, browser) is using camera. Try `--camera-index 1`. |
| Black screen | Privacy shutter closed | Open physical camera privacy shutter. |
| Permission Denied | OS Privacy settings blocked camera | In Windows/macOS Settings -> Privacy -> Camera, allow Python/VSCode access. |
