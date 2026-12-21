#!/usr/bin/env bash
set -euo pipefail
# Assemble 2,160 PNG frames @ 24 FPS + 48 kHz Stereo audio into THE_LAST_SOLDIER_FINAL.mp4
FRAMES_DIR="${1:-./renders/frames}"
AUDIO_FILE="${2:-./renders/audio_48k_stereo.wav}"
OUTPUT="${3:-./THE_LAST_SOLDIER_FINAL.mp4}"

ffmpeg -y -framerate 24 -i "$FRAMES_DIR/frame_%04d.png" \
  -i "$AUDIO_FILE" \
  -c:v libx264 -preset slow -crf 17 -pix_fmt yuv420p \
  -r 24 -frames:v 2160 -s 1920x1080 \
  -c:a aac -ar 48000 -ac 2 -b:a 192k \
  -movflags +faststart -shortest \
  "$OUTPUT"

ffprobe -v error -show_entries format=duration,size -show_entries stream=codec_name,width,height,sample_rate,channels,nb_frames -of default=noprint_wrappers=1 "$OUTPUT"
