/**
 * Systems 11 & 22: Advanced Skeletal Rig Presets loader (Humanoid, Quadruped, Robot, Creature).
 * Reads rig_presets.json exported from Rakan Studio and exposes bone/limb helpers.
 */
export class RigPresetLibrary {
  constructor(jsonData = null) {
    this.presets = jsonData?.presets || [];
  }

  getByCategory(category) {
    return this.presets.filter((p) => p.category === category);
  }

  getById(id) {
    return this.presets.find((p) => p.id === id) || null;
  }

  appendCustomBone(rig, { name, parentIndex = 1, role = 'UNKNOWN', lengthCm = 1.5, solver = 'SPRING' }) {
    const bones = [...(rig.bones || [])];
    bones.push({ name, parent: parentIndex, role, conf: 1, len: lengthCm, minDeg: -75, maxDeg: 75, solver, custom: true });
    return { ...rig, hasSkeleton: true, boneCount: bones.length, bones };
  }
}
