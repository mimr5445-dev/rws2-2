import { TOTAL_FRAMES, FPS, DURATION_SEC } from '../timeline/ShotDefinitions.js';
export class QualityValidator {
  static validate(meta) {
    return {
      durationOk: Math.abs((meta.durationSec || 0) - DURATION_SEC) < 0.5,
      framesOk: meta.frameCount === TOTAL_FRAMES,
      fpsOk: meta.fps === FPS,
      resolutionOk: meta.width === 1920 && meta.height === 1080,
      stereo48kOk: meta.audioSampleRate === 48000 && meta.audioChannels === 2,
    };
  }
}
