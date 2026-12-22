/**
 * System 7: Layered Animation Architecture (Three.js parity module).
 * Seven independent layers (BODY, LOCOMOTION, HANDS, HEAD, EYES, FACE, SECONDARY_CLOTH)
 * blend cleanly using OVERRIDE or ADDITIVE modes without cancelling each other.
 */
export const ANIMATION_LAYERS = [
  'BODY',
  'LOCOMOTION',
  'HANDS',
  'HEAD',
  'EYES',
  'FACE',
  'SECONDARY_CLOTH',
];

export class LayeredAnimationSystem {
  constructor(layerStates = null) {
    this.layers = new Map();
    for (const type of ANIMATION_LAYERS) {
      this.layers.set(type, {
        type,
        enabled: true,
        weight: type === 'SECONDARY_CLOTH' ? 0.8 : 0.95,
        blendMode: type === 'BODY' || type === 'LOCOMOTION' || type === 'EYES' ? 'OVERRIDE' : 'ADDITIVE',
      });
    }
    if (Array.isArray(layerStates)) {
      for (const s of layerStates) {
        if (this.layers.has(s.type)) this.layers.set(s.type, { ...s });
      }
    }
  }

  apply(type, baseValue, deltaValue) {
    const layer = this.layers.get(type);
    if (!layer || !layer.enabled || layer.weight <= 0.001) return baseValue;
    const w = Math.min(1, Math.max(0, layer.weight));
    return layer.blendMode === 'OVERRIDE'
      ? baseValue * (1 - w) + deltaValue * w
      : baseValue + deltaValue * w;
  }

  evaluatePose({ motion, emotion, gaze, timeSec, retargetScale = 1, windWeight = 0.35 }) {
    const ph = timeSec * (motion.cycleHz || 1.2) * (motion.effectiveSpeedScale || 1) * Math.PI * 2;
    const breath = Math.sin(timeSec * emotion.breathRateHz * Math.PI * 2) * (0.28 + emotion.tension * 0.2);

    return {
      pelvisOffsetY: this.apply('BODY', 0, breath) + this.apply('LOCOMOTION', 0, Math.abs(Math.sin(ph)) * (motion.bounceCm || 0) * retargetScale),
      bodyPitchDeg: this.apply('BODY', 0, (motion.bodyLeanDeg || 0) + emotion.spinePitchDeg),
      legSwingDeg: this.apply('LOCOMOTION', 0, Math.sin(ph) * (motion.strideDeg || 0) * retargetScale),
      armSwingDeg: this.apply('HANDS', 0, Math.sin(ph) * (motion.strideDeg || 0) * 0.8 * retargetScale),
      headYawDeg: this.apply('HEAD', 0, gaze.headYawDeg),
      headPitchDeg: this.apply('HEAD', 0, gaze.headPitchDeg),
      headTiltDeg: this.apply('HEAD', 0, emotion.headTiltDeg),
      eyeYawDeg: this.apply('EYES', 0, gaze.eyeYawDeg),
      eyePitchDeg: this.apply('EYES', 0, gaze.eyePitchDeg),
      blinkClose: this.layers.get('EYES')?.enabled ? gaze.blinkClose * (this.layers.get('EYES').weight || 1) : 0,
      face: {
        browLift: this.apply('FACE', 0, emotion.browLift),
        browTiltInner: this.apply('FACE', 0, emotion.browTiltInner),
        mouthCurve: this.apply('FACE', 0, emotion.mouthCurve),
        mouthOpen: this.apply('FACE', 0, emotion.mouthOpen),
      },
      secondarySwayDeg: this.apply('SECONDARY_CLOTH', 0, Math.sin(timeSec * 3.1) * 14 * windWeight),
    };
  }
}
