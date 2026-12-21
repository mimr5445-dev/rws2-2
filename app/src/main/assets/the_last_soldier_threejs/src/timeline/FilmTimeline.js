import { FPS, TOTAL_FRAMES, shotForFrame } from './ShotDefinitions.js';
export function evaluateTimeline(frameIndex) {
  const f = Math.max(0, Math.min(TOTAL_FRAMES - 1, Math.floor(frameIndex)));
  const t = f / FPS;
  const shot = shotForFrame(f);
  const localT = (f - shot.startFrame) / Math.max(1, shot.endFrame - shot.startFrame);
  const warmth = Math.max(0, Math.min(1, (t - 62.5) / 8.5));
  return { frameIndex: f, timeSec: t, shot, localT, warmth };
}
