"""PostureGuard - Computer Vision Entrypoint (Phase 10: Real-Time ML Inference)
Captures camera frames, extracts landmarks, runs trained ML posture classification,
applies sliding-window temporal smoothing, and renders real-time HUD with confidence
and explainable biomechanical diagnostics.
"""

import argparse
import os
import sys
import time
# Local imports
sys.path.insert(0, os.path.abspath(os.path.dirname(__file__)))
from camera import CameraManager, CameraNotFoundError, CameraPermissionError, cv2
from posture_monitor import PostureMonitorResult, RealtimePostureMonitor


def draw_hud(
    frame,
    fps: float,
    camera_index: int,
    res: PostureMonitorResult,
    mode_label: str = "LIVE",
    use_ml: bool = True,
    is_calibrated: bool = False,
    is_calibrating: bool = False,
):
    """Draws a clean, professional heads-up-display with ML posture classification."""
    h, w = frame.shape[:2]

    # Top status bar overlay
    overlay = frame.copy()
    cv2.rectangle(overlay, (0, 0), (w, 64), (15, 23, 42), -1)
    cv2.addWeighted(overlay, 0.88, frame, 0.12, 0, frame)

    # Title + calibration badge
    cal_tag = "CALIBRATING..." if is_calibrating else ("CAL" if is_calibrated else "UNCAL")
    cv2.putText(
        frame,
        f"PostureGuard ML [{cal_tag}]",
        (12, 26),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.58,
        (56, 189, 248) if is_calibrated else (255, 255, 255),
        2,
        cv2.LINE_AA,
    )

    # Posture state badge color
    state_colors = {
        "GOOD": (16, 185, 129),     # Emerald green
        "WARNING": (251, 191, 36),  # Amber yellow
        "POOR": (239, 68, 68),      # Coral red
        "UNKNOWN": (148, 163, 184), # Slate gray
    }
    state_color = state_colors.get(res.smoothed_class, (255, 255, 255))

    conf_pct = res.confidence * 100.0
    status_badge = f"[{res.smoothed_class}] {conf_pct:.1f}% ({res.primary_category})"
    cv2.putText(
        frame,
        status_badge,
        (275, 26),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.54,
        state_color,
        2,
        cv2.LINE_AA,
    )

    # FPS counter
    fps_text = f"FPS: {fps:.1f}"
    fps_size = cv2.getTextSize(fps_text, cv2.FONT_HERSHEY_SIMPLEX, 0.55, 2)[0]
    cv2.putText(
        frame,
        fps_text,
        (w - fps_size[0] - 12, 26),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.55,
        (241, 245, 249),
        2,
        cv2.LINE_AA,
    )

    # Secondary sub-bar (joint telemetry & probabilities)
    if is_calibrating:
        sub_text = "Sit tall facing your laptop webcam for 2 seconds to calibrate baseline..."
    elif res.smoothed_class != "UNKNOWN":
        p_str = f"G:{res.probabilities.get('GOOD', 0.0):.2f} W:{res.probabilities.get('WARNING', 0.0):.2f} P:{res.probabilities.get('POOR', 0.0):.2f}"
        feat_str = (
            f"Neck2D:{res.features.neck_inclination_deg:.1f} Pitch3D:{res.features.neck_forward_pitch_deg:.1f} "
            f"Tilt:{res.features.shoulder_tilt_deg:.1f} Ratio:{res.features.head_shoulder_ratio:.2f}"
        )
        sub_text = f"{p_str} | {feat_str}"
    else:
        sub_text = "Align shoulders and face towards webcam..."

    cv2.putText(
        frame,
        sub_text,
        (12, 50),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.41,
        (251, 191, 36) if is_calibrating else (148, 163, 184),
        1,
        cv2.LINE_AA,
    )

    # Bottom helper bar (explanations & controls)
    help_overlay = frame.copy()
    cv2.rectangle(help_overlay, (0, h - 42), (w, h), (15, 23, 42), -1)
    cv2.addWeighted(help_overlay, 0.80, frame, 0.20, 0, frame)

    if res.explanations:
        summary_text = f"Diagnosis: {res.explanations[0]}"
        if len(summary_text) > 78:
            summary_text = summary_text[:75] + "..."
    else:
        summary_text = f"Mode: {mode_label} | Camera: {camera_index}"

    cv2.putText(
        frame,
        summary_text,
        (12, h - 22),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.44,
        (226, 232, 240),
        1,
        cv2.LINE_AA,
    )
    cv2.putText(
        frame,
        "[C]=Calibrate Upright  |  [X]=Clear Cal  |  [R]=Reset Smooth  |  [Q]=Quit",
        (12, h - 6),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.38,
        (148, 163, 184),
        1,
        cv2.LINE_AA,
    )


def main():
    parser = argparse.ArgumentParser(
        description="PostureGuard Phase 10 - Real-Time ML Inference & Monitoring"
    )
    parser.add_argument(
        "--camera-index",
        type=int,
        default=0,
        help="Webcam device index (default: 0)",
    )
    parser.add_argument(
        "--width",
        type=int,
        default=640,
        help="Frame width (default: 640)",
    )
    parser.add_argument(
        "--height",
        type=int,
        default=480,
        help="Frame height (default: 480)",
    )
    parser.add_argument(
        "--no-mirror",
        action="store_true",
        help="Disable horizontal mirroring",
    )
    parser.add_argument(
        "--mock",
        action="store_true",
        help="Run in mock mode with synthetic frame & pose for testing",
    )
    parser.add_argument(
        "--window-size",
        type=int,
        default=10,
        help="Temporal smoothing window size in frames (default: 10)",
    )
    parser.add_argument(
        "--max-frames",
        type=int,
        default=0,
        help="Exit automatically after N frames",
    )
    parser.add_argument(
        "--backend-url",
        type=str,
        default="http://127.0.0.1:8000",
        help="FastAPI backend URL to push live webcam telemetry for mobile companion sync (default: http://127.0.0.1:8000)",
    )
    parser.add_argument(
        "--no-gui",
        action="store_true",
        help="Disable OpenCV preview window and run in terminal-only mode",
    )
    parser.add_argument(
        "--pose-model",
        type=str,
        default="models/pose_landmarker_lite.task",
        help="Path to MediaPipe pose landmarker .task file",
    )
    parser.add_argument(
        "--model-complexity",
        type=int,
        default=1,
        help="1=lite model (fast), 2=auto-prefer full model if installed",
    )

    args = parser.parse_args()
    backend_url = "" if (not args.backend_url or args.backend_url.strip().lower() in ("none", "off", "disabled")) else args.backend_url.strip()

    print("==================================================")
    print("  PostureGuard: Real-Time ML Posture Monitor      ")
    print("==================================================")
    print(f"Target Camera Index: {args.camera_index}")
    print(f"Resolution         : {args.width}x{args.height}")
    print(f"Temporal Window    : {args.window_size} frames")
    print(f"Mock Mode          : {args.mock}")
    print(f"Backend Sync URL   : {backend_url or 'Disabled'}")
    print("--------------------------------------------------")

    camera = CameraManager(
        camera_index=args.camera_index,
        width=args.width,
        height=args.height,
        mirror=not args.no_mirror,
        fps_limit=30,
        mock_mode=args.mock,
    )

    monitor = RealtimePostureMonitor(
        window_size=args.window_size,
        mock_mode=args.mock,
        model_complexity=args.model_complexity,
        pose_model_path=args.pose_model,
    )
    print(f"Pose Backend       : {monitor.pose_detector.backend}")
    print(f"ML Model Loaded    : {monitor.ml_inference.is_loaded}")
    print(f"Calibration Active : {monitor.is_calibrated}")

    try:
        camera.start()
        print(f"[SUCCESS] Real-time ML Posture Monitor active (Camera Index: {camera.camera_index}).")
        print("[INFO] Press 'q' or 'ESC' in the window to quit.")
    except (CameraNotFoundError, CameraPermissionError) as e:
        print(f"\n[WARNING] Physical Webcam Unavailable: {e}")
        print("[INFO] Automatically switching to Synthetic Pose Stream (--mock) so backend & mobile sync can run!")
        args.mock = True
        camera.mock_mode = True
        monitor.mock_mode = True
        monitor.pose_detector.mock_mode = True
        monitor.pose_detector.backend = "mock"
        camera.start()

    # Windows (nt) and macOS (darwin) provide native desktop GUI without a DISPLAY env var
    has_display = (not args.no_gui) and (
        (os.name == "nt") or (sys.platform == "darwin") or bool(os.environ.get("DISPLAY"))
    )
    if not has_display:
        os.environ["QT_QPA_PLATFORM"] = "offscreen"

    window_name = "PostureGuard - ML Posture Monitor"
    frames_processed = 0
    backend_synced_once = False
    backend_error_count = 0

    try:
        while camera.is_running():
            success, raw_frame, fps = camera.read_frame()
            if not success or raw_frame is None:
                time.sleep(0.05)
                continue

            frames_processed += 1

            # Execute full real-time ML inference pipeline
            res = monitor.process_frame(raw_frame, draw=True)

            # Push live webcam telemetry to FastAPI backend every 10 frames for mobile companion app
            if backend_url and frames_processed % 10 == 1 and res.features.is_valid:
                try:
                    import json as _json
                    import urllib.request as _req

                    payload = res.features.to_dict()
                    payload["session_id"] = "webcam_live"
                    req_obj = _req.Request(
                        f"{backend_url.rstrip('/')}/api/v1/analyze",
                        data=_json.dumps(payload).encode("utf-8"),
                        headers={"Content-Type": "application/json"},
                        method="POST",
                    )
                    with _req.urlopen(req_obj, timeout=1.0) as resp:
                        if resp.status == 200 and not backend_synced_once:
                            backend_synced_once = True
                            backend_error_count = 0
                            print(f"[BACKEND] Live posture telemetry streaming to {backend_url}")
                except Exception as sync_err:
                    backend_error_count += 1
                    if backend_error_count == 1 or backend_error_count % 10 == 0:
                        print(f"[BACKEND WARNING] Could not sync to {backend_url}: {sync_err}")

            mode_label = "MOCK" if args.mock else "LIVE"
            draw_hud(
                res.annotated_frame,
                fps=fps,
                camera_index=camera.camera_index,
                res=res,
                mode_label=mode_label,
                is_calibrated=monitor.is_calibrated,
                is_calibrating=monitor.is_calibrating,
            )

            if has_display:
                try:
                    cv2.imshow(window_name, res.annotated_frame)
                    key = cv2.waitKey(1) & 0xFF
                    if key == ord("q") or key == 27:
                        print("\n[INFO] Exit key pressed. Shutting down...")
                        break
                    elif key == ord("r"):
                        monitor.reset_smoothing()
                        print("[INFO] Temporal smoothing buffer reset.")
                    elif key == ord("c"):
                        monitor.start_calibration(2.0)
                        print("[INFO] Sit upright for 2 seconds to calibrate baseline...")
                    elif key == ord("x"):
                        monitor.clear_calibration()
                        print("[INFO] Calibration baseline cleared.")
                except Exception as cv_err:
                    has_display = False
                    print(f"[NOTE] GUI display unavailable ({cv_err}); continuing in terminal mode.")
            else:
                if frames_processed % 5 == 0:
                    print(
                        f"[STATUS] Frame {frames_processed} | Class: {res.smoothed_class} "
                        f"({res.confidence*100:.1f}%) | Primary: {res.primary_category} | "
                        f"Neck: {res.features.neck_inclination_deg:.1f}° | FPS: {fps:.1f}"
                    )

            if args.max_frames > 0 and frames_processed >= args.max_frames:
                break

    except KeyboardInterrupt:
        print("\n[INFO] KeyboardInterrupt received. Gracefully exiting...")
    finally:
        camera.release()
        monitor.close()
        if has_display:
            try:
                cv2.destroyAllWindows()
            except Exception:
                pass
        print("==================================================")
        print(f"  PostureGuard: ML Monitor Closed. Frames Processed: {frames_processed}")
        print("==================================================")


if __name__ == "__main__":
    main()
