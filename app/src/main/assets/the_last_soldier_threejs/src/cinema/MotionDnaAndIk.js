/**
 * Rakan Studios — Motion DNA & Analytical 2-Bone IK (Three.js Parity)
 * Systems #6, #12, #13, #14, #16:
 * Compound Motion DNA recipes with anticipation, follow-through, secondary spring lag,
 * and analytical cosine-law 2-bone arm IK solver for interaction targets.
 */

export const MOTION_DNA_PRESETS = Object.freeze({
  COMMANDER_STRIDE: {
    id: 'COMMANDER_STRIDE',
    labelAr: 'خطوة القائد',
    tempo: 1.0,
    anticipation: 0.25,
    followThrough: 0.45,
    secondaryLag: 0.35,
    balanceStiffness: 0.85,
    armSwingScale: 0.72,
    headSteadiness: 0.82
  },
  TACTICAL_STEALTH: {
    id: 'TACTICAL_STEALTH',
    labelAr: 'تسلل تكتيكي',
    tempo: 0.78,
    anticipation: 0.38,
    followThrough: 0.28,
    secondaryLag: 0.42,
    balanceStiffness: 0.92,
    armSwingScale: 0.45,
    headSteadiness: 0.90
  },
  HURRIED_RESCUE: {
    id: 'HURRIED_RESCUE',
    labelAr: 'إنقاذ عاجل',
    tempo: 1.38,
    anticipation: 0.18,
    followThrough: 0.62,
    secondaryLag: 0.65,
    balanceStiffness: 0.72,
    armSwingScale: 1.15,
    headSteadiness: 0.68
  },
  GUARD_WATCH: {
    id: 'GUARD_WATCH',
    labelAr: 'وقفة الحراسة',
    tempo: 0.60,
    anticipation: 0.30,
    followThrough: 0.32,
    secondaryLag: 0.24,
    balanceStiffness: 0.95,
    armSwingScale: 0.35,
    headSteadiness: 0.94
  },
  CIVILIAN_CALM: {
    id: 'CIVILIAN_CALM',
    labelAr: 'حركة طبيعية هادئة',
    tempo: 0.92,
    anticipation: 0.22,
    followThrough: 0.36,
    secondaryLag: 0.40,
    balanceStiffness: 0.78,
    armSwingScale: 0.85,
    headSteadiness: 0.76
  }
});

/**
 * Analytical 2-bone limb IK using the law of cosines.
 * Returns clamped joint angles (shoulderPitch, shoulderYaw, elbowFlex) and reach factor.
 */
export function solveTwoBoneArmIk(shoulder, target, upperLen = 0.34, lowerLen = 0.32) {
  const dx = target.x - shoulder.x;
  const dy = target.y - shoulder.y;
  const dz = target.z - shoulder.z;
  const rawDist = Math.hypot(dx, dy, dz);
  const maxReach = Math.max(0.01, (upperLen + lowerLen) * 0.995);
  const minReach = Math.max(0.01, Math.abs(upperLen - lowerLen) + 0.01);
  const dist = Math.min(maxReach, Math.max(minReach, rawDist));

  const cosElbow = clamp(
    (upperLen * upperLen + lowerLen * lowerLen - dist * dist) / (2 * upperLen * lowerLen),
    -1,
    1
  );
  const elbowInterior = Math.acos(cosElbow);
  const elbowFlex = Math.PI - elbowInterior;

  const cosShoulderOffset = clamp(
    (upperLen * upperLen + dist * dist - lowerLen * lowerLen) / (2 * upperLen * dist),
    -1,
    1
  );
  const shoulderOffset = Math.acos(cosShoulderOffset);

  const horiz = Math.hypot(dx, dz);
  const targetElevation = Math.atan2(dy, Math.max(1e-4, horiz));
  const shoulderPitch = targetElevation + shoulderOffset;
  const shoulderYaw = Math.atan2(dx, dz);

  return {
    shoulderPitch,
    shoulderYaw,
    elbowFlex,
    reachable: rawDist <= upperLen + lowerLen,
    reachRatio: rawDist / maxReach,
    clampedDistance: dist
  };
}

/**
 * Evaluates a Motion DNA profile for a given phase/time and optional interaction target.
 */
export function evaluateMotionDna(profile, timeSec, interactionTarget = null, shoulderOrigin = null) {
  const tempo = profile?.tempo ?? 1.0;
  const phase = timeSec * tempo * Math.PI * 2.0;
  const anticipation = profile?.anticipation ?? 0.25;
  const followThrough = profile?.followThrough ?? 0.4;
  const secondaryLag = profile?.secondaryLag ?? 0.35;

  const bodyBob = Math.sin(phase * 2.0) * 0.035 * (profile?.armSwingScale ?? 0.8);
  const spineAnticipation = Math.sin(phase - anticipation * 1.4) * 0.08 * anticipation;
  const followWave = Math.sin(phase - followThrough * 2.1) * 0.14 * followThrough;
  const cloakLag = Math.sin(phase * 2.0 - secondaryLag * 2.6) * 0.22 * secondaryLag;

  const weightShift = Math.sin(phase) * (1.0 - (profile?.balanceStiffness ?? 0.8) * 0.4) * 0.06;
  const ik =
    interactionTarget && shoulderOrigin
      ? solveTwoBoneArmIk(shoulderOrigin, interactionTarget, profile?.upperArmLen ?? 0.34, profile?.lowerArmLen ?? 0.32)
      : null;

  return {
    phase,
    bodyBob,
    spineAnticipation,
    followWave,
    cloakLag,
    weightShift,
    ik
  };
}

function clamp(v, lo, hi) {
  return Math.max(lo, Math.min(hi, v));
}
