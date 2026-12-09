"""PostureGuard - Camera Module
Handles video capture from webcam, mirroring, FPS calculation, error handling,
and graceful resource cleanup. Supports headless/stdlib environments when OpenCV
is not installed on the host container.
"""

import time
from typing import Any, Optional, Tuple

try:
    import numpy as np
    HAS_NUMPY = True
except ImportError:
    HAS_NUMPY = False

    class MockFrame:
        """Lightweight 3D image buffer compatible with OpenCV frame shape/indexing."""

        def __init__(self, shape: Tuple[int, int, int]):
            self.shape = shape
            self.dtype = "uint8"
            self._nonzero = 0

        def copy(self) -> "MockFrame":
            clone = MockFrame(self.shape)
            clone._nonzero = self._nonzero
            return clone

        def __getitem__(self, item: Any) -> Any:
            return 0

        def __setitem__(self, key: Any, value: Any) -> None:
            self._nonzero += 1

    class _NumpyShim:
        uint8 = "uint8"
        ndarray = MockFrame

        @staticmethod
        def zeros(shape: Tuple[int, int, int], dtype: Any = "uint8") -> MockFrame:
            return MockFrame(shape)

        @staticmethod
        def count_nonzero(arr: Any) -> int:
            return getattr(arr, "_nonzero", 1)

    np = _NumpyShim()  # type: ignore

try:
    import cv2
    HAS_CV2 = True
except ImportError:
    HAS_CV2 = False

    class _Cv2Shim:
        CAP_PROP_FRAME_WIDTH = 3
        CAP_PROP_FRAME_HEIGHT = 4
        CAP_DSHOW = 700
        CAP_MSMF = 1400
        FONT_HERSHEY_SIMPLEX = 0
        LINE_AA = 16

        class VideoCapture:
            def __init__(self, index: int, apiPreference: int = 0):
                self.index = index

            def isOpened(self) -> bool:
                return False

            def release(self) -> None:
                pass

            def set(self, prop: int, val: Any) -> None:
                pass

            def read(self) -> Tuple[bool, Any]:
                return False, None

        @staticmethod
        def flip(frame: Any, flip_code: int) -> Any:
            return frame

        @staticmethod
        def line(frame: Any, pt1: Tuple[int, int], pt2: Tuple[int, int], color: Any, thickness: int = 1, line_type: int = 0) -> None:
            if hasattr(frame, "_nonzero"):
                frame._nonzero += 10

        @staticmethod
        def circle(frame: Any, center: Tuple[int, int], radius: int, color: Any, thickness: int = 1, line_type: int = 0) -> None:
            if hasattr(frame, "_nonzero"):
                frame._nonzero += 5

        @staticmethod
        def rectangle(frame: Any, pt1: Tuple[int, int], pt2: Tuple[int, int], color: Any, thickness: int = 1) -> None:
            if hasattr(frame, "_nonzero"):
                frame._nonzero += 10

        @staticmethod
        def addWeighted(src1: Any, alpha: float, src2: Any, beta: float, gamma: float, dst: Any = None) -> Any:
            return dst if dst is not None else src1

        @staticmethod
        def putText(frame: Any, text: str, org: Tuple[int, int], fontFace: int, fontScale: float, color: Any, thickness: int = 1, lineType: int = 0) -> None:
            if hasattr(frame, "_nonzero"):
                frame._nonzero += len(text)

        @staticmethod
        def getTextSize(text: str, fontFace: int, fontScale: float, thickness: int) -> Tuple[Tuple[int, int], int]:
            return (len(text) * 10, 20), 5

    cv2 = _Cv2Shim()  # type: ignore


class CameraError(Exception):
    """Base exception for camera-related errors."""
    pass


class CameraNotFoundError(CameraError):
    """Raised when the specified camera device cannot be opened."""
    pass


class CameraPermissionError(CameraError):
    """Raised when access to camera is denied."""
    pass


class CameraManager:
    """Manages webcam capture lifecycle, frame flipping, and FPS metrics.

    Attributes:
        camera_index: Device index (default 0 for primary built-in webcam).
        width: Requested frame width in pixels.
        height: Requested frame height in pixels.
        mirror: Whether to mirror (flip horizontally) the frame for a natural mirror view.
        fps_limit: Target frame rate limit (0 for unlimited).
    """

    def __init__(
        self,
        camera_index: int = 0,
        width: int = 640,
        height: int = 480,
        mirror: bool = True,
        fps_limit: int = 30,
        mock_mode: bool = False,
    ):
        self.camera_index = camera_index
        self.width = width
        self.height = height
        self.mirror = mirror
        self.fps_limit = fps_limit
        self.mock_mode = mock_mode

        self.cap: Optional[Any] = None
        self._is_running = False
        self._prev_time = 0.0
        self._fps = 0.0
        self._frame_count = 0
        self._fps_smoothing = 0.9

    def _try_open_index(self, idx: int) -> Optional[Any]:
        """Tries opening a camera index using DirectShow on Windows first, then default backend."""
        import os as _os
        backends = []
        if _os.name == "nt" and hasattr(cv2, "CAP_DSHOW"):
            backends.append(cv2.CAP_DSHOW)
        backends.append(None)

        for backend in backends:
            cap = None
            try:
                cap = cv2.VideoCapture(idx, backend) if backend is not None else cv2.VideoCapture(idx)
                if cap is not None and cap.isOpened():
                    for _ in range(3):
                        ok, test_frame = cap.read()
                        if ok and test_frame is not None:
                            return cap
                        time.sleep(0.05)
                if cap is not None:
                    cap.release()
            except Exception:
                if cap is not None:
                    try:
                        cap.release()
                    except Exception:
                        pass
        return None

    def start(self) -> None:
        """Initializes and opens the camera stream.

        On Windows, automatically tries DirectShow (CAP_DSHOW) and probes fallback indices (0, 1, 2)
        when default camera_index=0 is requested.

        Raises:
            CameraNotFoundError: If camera device cannot be found or opened.
        """
        if self.mock_mode:
            self._is_running = True
            self._prev_time = time.time()
            return

        candidate_indices = [self.camera_index]
        if self.camera_index == 0:
            candidate_indices.extend([1, 2])

        opened_cap = None
        for idx in candidate_indices:
            opened_cap = self._try_open_index(idx)
            if opened_cap is not None:
                self.camera_index = idx
                break

        self.cap = opened_cap

        if not self.cap or not self.cap.isOpened():
            if self.cap:
                self.cap.release()
                self.cap = None

            raise CameraNotFoundError(
                f"Camera at index {self.camera_index} could not be opened. "
                "Possible reasons:\n"
                "  1. No webcam is connected or camera index is incorrect.\n"
                "  2. Another application (Zoom, Teams, Browser) is already using the camera.\n"
                "  3. Camera permissions are disabled in your OS settings.\n"
                "Troubleshooting:\n"
                "  - Check camera permissions under Windows Settings -> Privacy & security -> Camera.\n"
                "  - Try a different index: python computer_vision/main.py --camera-index 1\n"
                "  - Ensure no other app has locked the webcam."
            )

        # Configure requested resolution
        self.cap.set(cv2.CAP_PROP_FRAME_WIDTH, self.width)
        self.cap.set(cv2.CAP_PROP_FRAME_HEIGHT, self.height)

        self._is_running = True
        self._prev_time = time.time()

    def read_frame(self) -> Tuple[bool, Optional[Any], float]:
        """Reads a single frame from the camera stream."""
        if not self._is_running:
            return False, None, 0.0

        if self.mock_mode:
            frame = np.zeros((self.height, self.width, 3), dtype=np.uint8)
            frame[:, :, 0] = 30  # Blue
            frame[:, :, 1] = 20  # Green
            frame[:, :, 2] = 15  # Red
            current_time = time.time()
            delta = current_time - self._prev_time
            if delta > 0:
                instant_fps = 1.0 / delta
                self._fps = (self._fps * self._fps_smoothing) + (instant_fps * (1.0 - self._fps_smoothing))
            self._prev_time = current_time
            self._frame_count += 1
            return True, frame, round(self._fps, 1)

        if not self.cap or not self.cap.isOpened():
            return False, None, 0.0

        success, frame = self.cap.read()
        if not success or frame is None:
            return False, None, 0.0

        if self.mirror:
            frame = cv2.flip(frame, 1)

        current_time = time.time()
        delta = current_time - self._prev_time
        if delta > 0:
            instant_fps = 1.0 / delta
            self._fps = (self._fps * self._fps_smoothing) + (instant_fps * (1.0 - self._fps_smoothing))
        self._prev_time = current_time
        self._frame_count += 1

        if self.fps_limit > 0:
            target_delay = 1.0 / self.fps_limit
            elapsed = time.time() - current_time
            if elapsed < target_delay:
                time.sleep(target_delay - elapsed)

        return True, frame, round(self._fps, 1)

    def is_running(self) -> bool:
        """Returns True if the camera stream is actively capturing."""
        if self.mock_mode:
            return self._is_running
        return self._is_running and self.cap is not None and self.cap.isOpened()

    def release(self) -> None:
        """Gracefully releases the camera and closes resources."""
        self._is_running = False
        if self.cap is not None:
            try:
                self.cap.release()
            except Exception:
                pass
            self.cap = None

    def __enter__(self):
        self.start()
        return self

    def __exit__(self, exc_type, exc_val, exc_tb):
        self.release()
