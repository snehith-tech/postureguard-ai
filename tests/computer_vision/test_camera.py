"""Unit tests for PostureGuard Camera Module
Verifies initialization, frame reading, error handling, mirroring, and cleanup.
"""

import os
import sys
import unittest

# Ensure computer_vision is on the Python path
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision")))

from camera import CameraManager, CameraNotFoundError, CameraError


class TestCameraManager(unittest.TestCase):
    def test_initialization_defaults(self):
        """Test default parameters for CameraManager."""
        cam = CameraManager()
        self.assertEqual(cam.camera_index, 0)
        self.assertEqual(cam.width, 640)
        self.assertEqual(cam.height, 480)
        self.assertTrue(cam.mirror)
        self.assertEqual(cam.fps_limit, 30)
        self.assertFalse(cam.is_running())

    def test_custom_parameters(self):
        """Test custom resolution and mirror settings."""
        cam = CameraManager(camera_index=1, width=1280, height=720, mirror=False, fps_limit=60)
        self.assertEqual(cam.camera_index, 1)
        self.assertEqual(cam.width, 1280)
        self.assertEqual(cam.height, 720)
        self.assertFalse(cam.mirror)
        self.assertEqual(cam.fps_limit, 60)

    def test_mock_stream_capture(self):
        """Test mock stream capture for automated CI/headless testing."""
        cam = CameraManager(width=320, height=240, mock_mode=True)
        cam.start()
        self.assertTrue(cam.is_running())

        success, frame, fps = cam.read_frame()
        self.assertTrue(success)
        self.assertIsNotNone(frame)
        self.assertEqual(frame.shape, (240, 320, 3))
        self.assertGreaterEqual(fps, 0.0)

        cam.release()
        self.assertFalse(cam.is_running())

    def test_context_manager(self):
        """Test that CameraManager functions as a context manager."""
        with CameraManager(width=160, height=120, mock_mode=True) as cam:
            self.assertTrue(cam.is_running())
            success, frame, _ = cam.read_frame()
            self.assertTrue(success)
            self.assertIsNotNone(frame)
        self.assertFalse(cam.is_running())

    def test_invalid_camera_error(self):
        """Test that invalid camera index raises CameraNotFoundError."""
        # Using a high camera index that doesn't exist (e.g. 99)
        cam = CameraManager(camera_index=99, mock_mode=False)
        with self.assertRaises(CameraNotFoundError) as ctx:
            cam.start()
        self.assertIn("could not be opened", str(ctx.exception))


if __name__ == "__main__":
    unittest.main()
