import { shotForFrame } from '../timeline/ShotDefinitions.js';
export class ShotController {
  getShot(frame) { return shotForFrame(frame); }
}
