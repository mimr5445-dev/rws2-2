import { SHOTS } from '../timeline/ShotDefinitions.js';
export class RenderQueue {
  constructor() { this.batches = SHOTS.map(s => ({ code: s.code, startFrame: s.startFrame, endFrame: s.endFrame, status: 'PENDING' })); }
}
