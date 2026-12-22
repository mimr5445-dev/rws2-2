/**
 * Rakan Studios — Adaptive LOD, Quantized 24 FPS Pose Cache & Self-Validation (Three.js Parity)
 * Systems #65, #67, #68, #72:
 * Classifies entities into LOD0/LOD1/LOD2 based on camera distance, caches quantized
 * 24 FPS poses with LRU eviction, and validates scene readiness.
 */

export const LOD_TIERS = Object.freeze({
  LOD0_FULL: 'LOD0_FULL',
  LOD1_BALANCED: 'LOD1_BALANCED',
  LOD2_SIMPLIFIED: 'LOD2_SIMPLIFIED'
});

export function classifyLodTier(entityPos, cameraPos, settings = {}) {
  const lod0Dist = settings.lod0Distance ?? 5.5;
  const lod1Dist = settings.lod1Distance ?? 11.5;
  const d = Math.hypot(
    (entityPos.x ?? 0) - (cameraPos.x ?? 0),
    (entityPos.y ?? 0) - (cameraPos.y ?? 0),
    (entityPos.z ?? 0) - (cameraPos.z ?? 0)
  );
  if (d <= lod0Dist) return LOD_TIERS.LOD0_FULL;
  if (d <= lod1Dist) return LOD_TIERS.LOD1_BALANCED;
  return LOD_TIERS.LOD2_SIMPLIFIED;
}

export class SimulationPoseCache {
  constructor(maxEntries = 360) {
    this.maxEntries = Math.max(16, maxEntries);
    this.store = new Map();
    this.hits = 0;
    this.misses = 0;
  }

  static makeKey(entityId, timeSec, tier, motionDnaId = 'DEFAULT') {
    const frame24 = Math.round((Number(timeSec) || 0) * 24);
    return `${entityId}|${frame24}|${tier}|${motionDnaId}`;
  }

  get(key) {
    if (this.store.has(key)) {
      const value = this.store.get(key);
      this.store.delete(key);
      this.store.set(key, value);
      this.hits += 1;
      return value;
    }
    this.misses += 1;
    return null;
  }

  put(key, value) {
    if (this.store.has(key)) {
      this.store.delete(key);
    } else if (this.store.size >= this.maxEntries) {
      const oldestKey = this.store.keys().next().value;
      this.store.delete(oldestKey);
    }
    this.store.set(key, value);
  }

  clear() {
    this.store.clear();
    this.hits = 0;
    this.misses = 0;
  }

  getHitRatePercent() {
    const total = this.hits + this.misses;
    return total === 0 ? 0 : Math.round((this.hits / total) * 100);
  }
}

export function validateCinemaScene(sceneEntities = [], dialogueLines = [], poseCache = null) {
  const checks = [];
  checks.push({
    id: 'entities_present',
    passed: sceneEntities.length > 0,
    detail: `عدد الكيانات: ${sceneEntities.length}`
  });
  checks.push({
    id: 'dialogue_ready',
    passed: dialogueLines.every((l) => typeof l.text === 'string' && l.text.trim().length > 0),
    detail: `أسطر الحوار: ${dialogueLines.length}`
  });
  checks.push({
    id: 'cache_bounded',
    passed: !poseCache || poseCache.store.size <= poseCache.maxEntries,
    detail: poseCache ? `عناصر الذاكرة المؤقتة: ${poseCache.store.size}/${poseCache.maxEntries}` : 'الذاكرة المؤقتة غير مفعلة'
  });
  return {
    allPassed: checks.every((c) => c.passed),
    checks
  };
}
