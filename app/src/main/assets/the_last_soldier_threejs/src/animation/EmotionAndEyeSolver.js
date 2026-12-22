/**
 * Systems 20 & 21: Multi-Emotion Blending & Eye Tracking Solver (Three.js parity).
 */
export class EmotionBlender {
  static evaluate(weights = {}, timeSec = 0, faceInf = 1.0, bodyInf = 0.85) {
    const fear = weights.FEAR || 0;
    const sad = weights.SADNESS || 0;
    const anger = weights.ANGER || 0;
    const surprise = weights.SURPRISE || 0;
    const calm = weights.CALM || 0;
    const resolve = weights.RESOLVE || 0;
    const sum = Math.max(0.001, fear + sad + anger + surprise + calm + resolve);
    const tension = Math.min(1, (fear * 0.9 + anger * 0.95 + surprise * 0.7 + resolve * 0.5) / sum);
    const tremor = fear > 0.35 ? Math.sin(timeSec * 14) * fear * 1.6 : 0;

    return {
      browLift: Math.max(-1, Math.min(1, ((surprise * 0.95 + fear * 0.6 - anger * 0.85 - resolve * 0.25) / sum) * 1.4 * faceInf)),
      browTiltInner: Math.max(-1, Math.min(1, ((anger * 0.9 + resolve * 0.35 - sad * 0.95 - fear * 0.55) / sum) * 1.3 * faceInf)),
      mouthCurve: Math.max(-1, Math.min(1, ((calm * 0.28 + resolve * 0.2 - sad * 0.9 - anger * 0.55 - fear * 0.4) / sum) * 1.2 * faceInf)),
      mouthOpen: Math.max(0, Math.min(1, ((surprise * 0.85 + fear * 0.55 + anger * 0.4) / sum) * faceInf)),
      spinePitchDeg: ((fear * 14 + sad * 18 + anger * 10 - resolve * 6 - surprise * 7) / sum) * bodyInf + tremor,
      headTiltDeg: ((sad * 12 - fear * 6 + resolve * 3 - surprise * 4) / sum) * bodyInf,
      breathRateHz: 0.28 + tension * 0.55,
      tension,
    };
  }
}

export class EyeTrackingSolver {
  static evaluate({ eyePos, targetPos, entityYawDeg = 0, timeSec = 0, headFollowRatio = 0.38, autoBlink = true, microSaccades = true, tension = 0.2 }) {
    let rawYaw = 0;
    let rawPitch = 0;
    if (eyePos && targetPos) {
      const dx = targetPos.x - eyePos.x;
      const dy = targetPos.y - eyePos.y;
      const dz = targetPos.z - eyePos.z;
      const horiz = Math.max(0.05, Math.hypot(dx, dz));
      rawYaw = ((Math.atan2(dx, dz) * 180) / Math.PI) - entityYawDeg;
      rawYaw = ((rawYaw + 540) % 360) - 180;
      rawPitch = -((Math.atan2(dy, horiz) * 180) / Math.PI);
    }
    const sacY = microSaccades ? Math.sin(timeSec * 2.3) * 1.4 + Math.sin(timeSec * 5.7) * 0.7 : 0;
    const sacP = microSaccades ? Math.sin(timeSec * 1.9) * 1.1 : 0;
    const totalY = Math.max(-68, Math.min(68, rawYaw + sacY));
    const totalP = Math.max(-42, Math.min(42, rawPitch + sacP));
    const headYawDeg = Math.max(-42, Math.min(42, totalY * headFollowRatio));
    const headPitchDeg = Math.max(-28, Math.min(28, totalP * headFollowRatio));
    const period = Math.max(1.8, 3.8 - tension * 1.3);
    const phase = timeSec % period;
    const blinkClose = autoBlink && phase < 0.18 ? Math.sin((phase / 0.18) * Math.PI) : 0;

    return {
      headYawDeg,
      headPitchDeg,
      eyeYawDeg: Math.max(-32, Math.min(32, totalY - headYawDeg)),
      eyePitchDeg: Math.max(-22, Math.min(22, totalP - headPitchDeg)),
      blinkClose,
    };
  }
}
