/**
 * Systems 8 & 9: Precompiled Motion Graph & Motion Matching Engine (Three.js parity).
 */
export class MotionGraphEngine {
  constructor(graphData = null) {
    this.nodes = graphData?.nodes || [
      { id: 'IDLE', cycleHz: 0.55, strideDeg: 0, bodyLeanDeg: 0, bounceCm: 0.08 },
      { id: 'OBSERVE', cycleHz: 0.8, strideDeg: 5, bodyLeanDeg: 4, bounceCm: 0.1 },
      { id: 'SNEAK', cycleHz: 1.35, strideDeg: 16, bodyLeanDeg: 14, bounceCm: 0.12 },
      { id: 'WALK', cycleHz: 1.85, strideDeg: 26, bodyLeanDeg: 5, bounceCm: 0.22 },
      { id: 'RUN', cycleHz: 3.2, strideDeg: 44, bodyLeanDeg: 17, bounceCm: 0.55 },
      { id: 'JUMP', cycleHz: 1.65, strideDeg: 30, bodyLeanDeg: 10, bounceCm: 1.4 },
      { id: 'COMBAT_AIM', cycleHz: 1.25, strideDeg: 12, bodyLeanDeg: 11, bounceCm: 0.08 },
      { id: 'INTERACT', cycleHz: 1.0, strideDeg: 8, bodyLeanDeg: 12, bounceCm: 0.1 },
      { id: 'RECOVER', cycleHz: 0.7, strideDeg: 6, bodyLeanDeg: -4, bounceCm: 0.14 },
    ];
    this.edges = graphData?.edges || [];
    this.clips = graphData?.clips || [
      { clipId: 'clip_idle_breathe', stateId: 'IDLE', idealSpeed01: 0, idealHeadingDeg: 0, energy01: 0.08 },
      { clipId: 'clip_walk_forward', stateId: 'WALK', idealSpeed01: 0.45, idealHeadingDeg: 0, energy01: 0.45 },
      { clipId: 'clip_run_sprint', stateId: 'RUN', idealSpeed01: 0.88, idealHeadingDeg: 0, energy01: 0.88 },
    ];
  }

  matchBest({ activeState = 'IDLE', targetSpeed01 = 0, desiredHeadingDeg = 0, intensity01 = 0.7 }) {
    const scored = this.clips
      .map((clip) => {
        const speedDiff = Math.abs(clip.idealSpeed01 - targetSpeed01) * 2.4;
        const headingDiff = (Math.abs(clip.idealHeadingDeg - desiredHeadingDeg) / 90) * 0.85;
        const energyDiff = Math.abs(clip.energy01 - (targetSpeed01 * 0.72 + intensity01 * 0.28)) * 1.15;
        const bias = clip.stateId === activeState ? -0.18 : 0.08;
        return { clip, cost: Math.max(0, speedDiff + headingDiff + energyDiff + bias) };
      })
      .sort((a, b) => a.cost - b.cost);
    const best = scored[0]?.clip || this.clips[0];
    const node = this.nodes.find((n) => n.id === best.stateId) || this.nodes[0];
    return {
      ...node,
      matchedClip: best,
      matchCost: scored[0]?.cost || 0,
      effectiveSpeedScale: (0.5 + targetSpeed01 * 1.15) * (0.65 + intensity01 * 0.55),
    };
  }
}

/**
 * System 10: Motion Retargeter adapting stride and grounding across different rig heights.
 */
export class MotionRetargeter {
  static computeStrideScale(sourceRig, targetRig) {
    const srcH = Math.max(1, sourceRig?.targetHeightCm || 10);
    const tgtH = Math.max(1, targetRig?.targetHeightCm || 10);
    return Math.min(1.55, Math.max(0.55, Math.sqrt(srcH / tgtH)));
  }
}
