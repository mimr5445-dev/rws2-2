import { evaluateTimeline } from '../timeline/FilmTimeline.js';
export class TimelineController {
  evaluate(frameIndex) { return evaluateTimeline(frameIndex); }
}
