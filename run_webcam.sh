#!/bin/bash
# PostureGuard - Quick Launcher for Computer Vision Webcam Module
export PYTHONPATH="/app/applet/.pyenv/lib/python3.11/site-packages:$PYTHONPATH"

echo "=========================================="
echo " Starting PostureGuard Webcam Monitor...  "
echo "=========================================="

python3 computer_vision/main.py "$@"
