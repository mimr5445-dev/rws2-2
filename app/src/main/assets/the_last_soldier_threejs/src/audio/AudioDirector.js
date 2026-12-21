import { CLASH_EVENTS, GIANT_FOOTSTEPS_SEC } from '../timeline/EventDefinitions.js';
export class AudioDirector {
  getSpec() { return { sampleRate: 48000, channels: 2, clashEvents: CLASH_EVENTS, footsteps: GIANT_FOOTSTEPS_SEC }; }
}
