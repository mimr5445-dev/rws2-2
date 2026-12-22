// ik.js — smart bones: analytic two-bone IK (arms/legs) with draggable targets and head look-at
import * as THREE from 'three';

const _v1 = new THREE.Vector3();
const _v2 = new THREE.Vector3();
const _v3 = new THREE.Vector3();
const _v4 = new THREE.Vector3();
const _v5 = new THREE.Vector3();
const _q1 = new THREE.Quaternion();
const _q2 = new THREE.Quaternion();

function worldPos(obj, out = new THREE.Vector3()) {
  obj.updateWorldMatrix(true, false);
  return out.setFromMatrixPosition(obj.matrixWorld);
}

function aimWorld(bone, curDir, desiredDir) {
  if (curDir.lengthSq() < 1e-10 || desiredDir.lengthSq() < 1e-10) return;
  curDir.normalize();
  desiredDir.normalize();
  if (curDir.dot(desiredDir) > 0.99999) return;
  _q1.setFromUnitVectors(curDir, desiredDir);
  bone.getWorldQuaternion(_q2);
  _q2.premultiply(_q1);
  if (bone.parent) {
    bone.parent.getWorldQuaternion(_q1);
    _q1.invert();
    _q2.premultiply(_q1);
  }
  bone.quaternion.copy(_q2);
  bone.updateWorldMatrix(false, true);
}

export class TwoBoneIK {
  /** chain: {id, label, root, mid, end} — bone names */
  constructor(actor, chain) {
    this.actor = actor;
    this.chain = chain;
    this.rootBone = actor.boneByName.get(chain.root.toLowerCase());
    this.midBone = actor.boneByName.get(chain.mid.toLowerCase());
    this.endBone = actor.boneByName.get(chain.end.toLowerCase());
    this.enabled = true;
    this.strength = 1;
    this.target = worldPos(this.endBone).clone();
    this.pole = new THREE.Vector3(0, 0, 1);

    // visual target
    const geo = new THREE.SphereGeometry(0.045, 12, 12);
    const mat = new THREE.MeshBasicMaterial({ color: 0xffd166, depthTest: false, transparent: true, opacity: 0.95 });
    this.gizmo = new THREE.Mesh(geo, mat);
    this.gizmo.name = '__ik_target';
    this.gizmo.position.copy(this.target);
    this.gizmo.renderOrder = 999;
  }

  captureTarget() {
    this.target.copy(worldPos(this.endBone));
    this.gizmo.position.copy(this.target);
  }

  solve() {
    if (!this.enabled || !this.rootBone || !this.midBone || !this.endBone) return;
    const A = worldPos(this.rootBone, _v1);
    const B = worldPos(this.midBone, _v2);
    const C = worldPos(this.endBone, _v3);
    const T = this.target;

    const l1 = A.distanceTo(B);
    const l2 = B.distanceTo(C);
    if (l1 < 1e-5 || l2 < 1e-5) return;

    const dMax = (l1 + l2) * 0.9999;
    const dMin = Math.abs(l1 - l2) + 1e-4;
    const d = THREE.MathUtils.clamp(A.distanceTo(T), dMin, dMax);

    // direction from A to T
    const dirAT = _v4.copy(T).sub(A);
    if (dirAT.lengthSq() < 1e-10) return;
    dirAT.normalize();

    // desired elbow position on the circle around axis dirAT
    const x = (d * d + l1 * l1 - l2 * l2) / (2 * d);
    const hSq = Math.max(l1 * l1 - x * x, 0);
    const h = Math.sqrt(hSq);

    // circle basis — keep the CURRENT bend direction to avoid flipping
    let up = _v5.copy(B).sub(A).normalize();
    // component perpendicular to dirAT
    const perp = up.clone().addScaledVector(dirAT, -up.dot(dirAT));
    if (perp.lengthSq() < 1e-8) {
      // straight chain — use pole hint
      perp.copy(this.pole).addScaledVector(dirAT, -this.pole.dot(dirAT));
    }
    if (perp.lengthSq() < 1e-8) perp.set(0, 1, 0).addScaledVector(dirAT, -dirAT.y);
    perp.normalize();

    const E = new THREE.Vector3().copy(A).addScaledVector(dirAT, x).addScaledVector(perp, h);

    // 1) rotate root so B follows E
    const curRootDir = new THREE.Vector3().copy(B).sub(A);
    const wantRootDir = new THREE.Vector3().copy(E).sub(A);
    if (this.strength >= 0.999) aimWorld(this.rootBone, curRootDir, wantRootDir);
    else {
      const q0 = this.rootBone.quaternion.clone();
      aimWorld(this.rootBone, curRootDir, wantRootDir);
      this.rootBone.quaternion.slerpQuaternions(q0, this.rootBone.quaternion, this.strength);
      this.rootBone.updateWorldMatrix(false, true);
    }

    // 2) rotate mid so C follows T
    const B2 = worldPos(this.midBone, _v2);
    const C2 = worldPos(this.endBone, _v3);
    const curMidDir = new THREE.Vector3().copy(C2).sub(B2);
    const wantMidDir = new THREE.Vector3().copy(T).sub(B2);
    if (this.strength >= 0.999) aimWorld(this.midBone, curMidDir, wantMidDir);
    else {
      const q0 = this.midBone.quaternion.clone();
      aimWorld(this.midBone, curMidDir, wantMidDir);
      this.midBone.quaternion.slerpQuaternions(q0, this.midBone.quaternion, this.strength);
      this.midBone.updateWorldMatrix(false, true);
    }
  }

  dispose() {
    if (this.gizmo.parent) this.gizmo.parent.remove(this.gizmo);
    this.gizmo.geometry.dispose();
    this.gizmo.material.dispose();
  }
}

/** Head/eyes look-at: rotate head bone toward a world target (limited cone) */
export class LookAt {
  constructor(actor, boneNameRe = /head|neck/i, maxAngle = 0.9) {
    this.actor = actor;
    this.bone = actor.findBone(boneNameRe);
    this.enabled = false;
    this.target = new THREE.Vector3(0, 1.6, 5);
    this.maxAngle = maxAngle;
    this.weight = 1;
    this.pole = new THREE.Vector3(0, 1, 0);
  }

  solve() {
    if (!this.enabled || !this.bone) return;
    const B = worldPos(this.bone, _v1);
    const curDir = new THREE.Vector3(0, 0, 1);
    // apply current world rotation to a base forward axis
    this.bone.getWorldQuaternion(_q1);
    curDir.applyQuaternion(_q1);
    const want = _v2.copy(this.target).sub(B).normalize();
    const dot = THREE.MathUtils.clamp(curDir.dot(want), -1, 1);
    const ang = Math.acos(dot);
    if (ang < 1e-4) return;
    const clamped = Math.min(ang, this.maxAngle);
    _q2.setFromUnitVectors(curDir, want);
    // slerp a fraction (clamped angle)
    _q2.slerp(new THREE.Quaternion(), 1 - clamped / ang);
    this.bone.getWorldQuaternion(_q1);
    _q1.premultiply(_q2);
    if (this.bone.parent) {
      this.bone.parent.getWorldQuaternion(_q2);
      _q2.invert();
      _q1.premultiply(_q2);
    }
    this.bone.quaternion.copy(_q1);
    this.bone.updateWorldMatrix(false, true);
  }
}

export class IKManager {
  constructor(scene) {
    this.scene = scene;
    this.chains = []; // TwoBoneIK
    this.lookAts = []; // LookAt
  }

  addChain(actor, chainDef) {
    // remove existing with same id for this actor
    this.removeChain(actor, chainDef.id);
    const ik = new TwoBoneIK(actor, chainDef);
    this.scene.add(ik.gizmo);
    this.chains.push(ik);
    actor.ikChains.push(ik);
    return ik;
  }

  removeChain(actor, id) {
    this.chains = this.chains.filter((c) => {
      if (c.actor === actor && c.chain.id === id) {
        c.dispose();
        return false;
      }
      return true;
    });
    actor.ikChains = actor.ikChains.filter((c) => c.chain.id !== id);
  }

  removeActor(actor) {
    this.chains = this.chains.filter((c) => {
      if (c.actor === actor) { c.dispose(); return false; }
      return true;
    });
    actor.ikChains = [];
    this.lookAts = this.lookAts.filter((l) => l.actor !== actor);
  }

  addLookAt(actor) {
    const la = new LookAt(actor);
    this.lookAts.push(la);
    return la;
  }

  findChain(actor, id) {
    return this.chains.find((c) => c.actor === actor && c.chain.id === id);
  }

  /** pick IK target gizmos for raycasting */
  pickables() {
    return this.chains.filter((c) => c.enabled).map((c) => c.gizmo);
  }

  update() {
    for (const c of this.chains) {
      if (c.enabled) {
        c.gizmo.position.copy(c.target);
        c.solve();
      }
    }
    for (const l of this.lookAts) {
      if (l.enabled) l.solve();
    }
  }
}
