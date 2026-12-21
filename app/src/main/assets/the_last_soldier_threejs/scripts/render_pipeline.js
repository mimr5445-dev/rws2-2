import fs from 'node:fs';
import { SHOTS, TOTAL_FRAMES, FPS } from '../src/timeline/ShotDefinitions.js';

// Progressive batch render queue manifest generator & resumable runner skeleton.
const manifestPath = './renders/render_manifest.json';
fs.mkdirSync('./renders/frames', { recursive: true });

const manifest = fs.existsSync(manifestPath)
  ? JSON.parse(fs.readFileSync(manifestPath, 'utf8'))
  : {
      title: 'THE LAST SOLDIER',
      fps: FPS,
      totalFrames: TOTAL_FRAMES,
      width: 1920,
      height: 1080,
      audio: 'Stereo 48 kHz AAC',
      batches: SHOTS.map(s => ({ code: s.code, startFrame: s.startFrame, endFrame: s.endFrame, status: 'PENDING' })),
    };

fs.writeFileSync(manifestPath, JSON.stringify(manifest, null, 2));
console.log(`Manifest ready: ${manifest.batches.length} shot batches (${TOTAL_FRAMES} frames @ ${FPS} FPS).`);
