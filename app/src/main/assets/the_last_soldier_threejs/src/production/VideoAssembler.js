export class VideoAssembler {
  static ffmpegCommand() { return 'bash scripts/assemble_ffmpeg.sh ./renders/frames ./renders/audio_48k_stereo.wav ./THE_LAST_SOLDIER_FINAL.mp4'; }
}
