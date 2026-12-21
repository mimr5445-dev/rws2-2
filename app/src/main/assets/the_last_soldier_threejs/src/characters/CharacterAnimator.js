export class CharacterAnimator {
  static applyBreathing(obj, t) { obj.scale.y = 1 + Math.sin(t * 2.1) * 0.012; }
}
