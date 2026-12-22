// Ragdoll physics on Rapier: a body for every main bone, anatomical joint
// limits, and muscle tone that fades. Used live in the lab and baked into
// the film timeline as an exact, repeatable motion.
import RAPIER from '@dimforge/rapier3d-compat';
import * as THREE from 'three';
import { BakedClip, SIDES } from './rig.js';

const V = (x = 0, y = 0, z = 0) => new THREE.Vector3(x, y, z), Q = () => new THREE.Quaternion();
let ready = null; export const initPhysics = () => (ready ||= RAPIER.init({}));

// joint: [parent, end joint, radius, mass share, joint kind, limits]
const D = Math.PI / 180;
const PARTS = [
  ['hips', null, null, 0.105, 13], ['chest', 'hips', 'neck', 0.125, 27, 'ball', [[-55, 25], [-30, 30], [-28, 28]]], ['head', 'chest', null, 0.095, 5, 'ball', [[-40, 45], [-60, 60], [-35, 35]]],
];
for (const s of SIDES) { const m = s === 'l' ? 1 : -1; PARTS.push(
  [s + 'UpperArm', 'chest', s + 'LowerArm', 0.046, 2.1, 'arm', [[-60, 60], [-85, 85], [-80, 80]]], [s + 'LowerArm', s + 'UpperArm', s + 'Hand', 0.037, 1.3, 'elbow', [-2, 142]], [s + 'Hand', s + 'LowerArm', s + 'Middle1', 0.034, 0.5, 'arm', [[-40, 40], [-50, 50], [-60, 60]]],
  [s + 'Thigh', 'hips', s + 'Calf', 0.072, 8, 'ball', [[-105, 22], [-35, 35], m > 0 ? [-18, 48] : [-48, 18]]], [s + 'Calf', s + 'Thigh', s + 'Foot', 0.05, 3.6, 'knee', [-1, 138]], [s + 'Foot', s + 'Calf', s + 'Toe', 0.042, 1, 'ball', [[-28, 42], [-14, 14], [-16, 16]]]); }

export class Ragdoll {
  /** Starts from the pose the actor's bones have right now. `vel(joint)` gives start speeds. */
  constructor(world, actor, { vel, tone = 0.35, drive } = {}) {
    this.world = world; this.actor = actor; this.tone = tone; const rig = actor.rig, k = (actor.data.scale || 1); this.k = k; this.parts = new Map();
    const at = (j) => { const i = this.index(j); return i === undefined ? null : rig.worldP[i]; };
    const group = (0x0002 << 16) | 0x0005; // limbs meet the world and props, not each other's neighbours
    actor.root.updateMatrixWorld(true);
    for (const [j, parent, end, r, mass, kind, lim] of PARTS) {
      const i = this.index(j); if (i === undefined) continue; const p0 = rig.worldP[i]; const b = actor.bones[i]; const p = V().setFromMatrixPosition(b.matrixWorld), q = b.getWorldQuaternion(Q()).multiply(rig.worldQ[i].clone().invert()).normalize();
      const rb = world.createRigidBody(RAPIER.RigidBodyDesc.dynamic().setTranslation(p.x, p.y, p.z).setRotation(q).setLinearDamping(0.08).setAngularDamping(1.4).setCcdEnabled(true).setAdditionalSolverIterations(6));
      const e0 = end && at(end), w = this.width(); let desc, off = V();
      if (j === 'hips') { desc = RAPIER.ColliderDesc.capsule(Math.max(0.02, w.hip * 0.55) * k, r * k); desc.setRotation(Q().setFromAxisAngle(V(0, 0, 1), Math.PI / 2)); }
      else if (j === 'head') { off.set(0, 0.075, 0.02); desc = RAPIER.ColliderDesc.ball(r * k); }
      else if (j === 'chest') { const top = (e0 || p0.clone().add(V(0, 0.3, 0))).clone().sub(p0); off.copy(top).multiplyScalar(0.5); desc = RAPIER.ColliderDesc.roundCuboid(Math.max(0.05, w.sh * 0.72) * k, Math.max(0.05, top.length() * 0.4) * k, 0.055 * k, 0.045 * k); }
      else if (/Foot/.test(j)) { const l = e0 ? e0.clone().sub(p0) : V(0, -0.06, 0.12); off.set(l.x * 0.45, l.y * 0.55, l.z * 0.5 + 0.01); desc = RAPIER.ColliderDesc.roundCuboid(0.028 * k, Math.max(0.012, Math.abs(l.y) * 0.3) * k, 0.095 * k, 0.018 * k); }
      else { const l = e0 ? e0.clone().sub(p0) : V(0, -0.1, 0); if (/Hand/.test(j)) l.multiplyScalar(1.35); off.copy(l).multiplyScalar(0.5); desc = RAPIER.ColliderDesc.capsule(Math.max(0.01, l.length() / 2 - r * 0.5) * k, r * k); desc.setRotation(Q().setFromUnitVectors(V(0, 1, 0), l.normalize())); }
      off.multiplyScalar(k); desc.setTranslation(off.x, off.y, off.z).setMass(mass * k * k * k).setFriction(0.85).setRestitution(0.05).setCollisionGroups(group);
      const col = world.createCollider(desc, rb); const part = { j, i, rb, col, kind, lim, parent: this.parts.get(parent) || null, rest0: rig.worldQ[i].clone(), restInv: rig.worldQ[i].clone().invert(), mass }; this.parts.set(j, part); if (vel) { const v = vel(j); if (v) { rb.setLinvel(v.lin, true); rb.setAngvel(v.ang, true); } }
      if (part.parent) this.connect(part, p0, rig.worldP[part.parent.i], end && at(end));
    }
    this.setTone(tone, drive ?? 1);
  }
  index(j) { const J = this.actor.rig.jointIndex; return j === 'chest' ? J.get('chest') ?? J.get('upperChest') ?? J.get('spine') : J.get(j); }
  width() { const P = this.actor.rig.P, l = P('lUpperArm'), r = P('rUpperArm'), a = P('lThigh'), b = P('rThigh'); return { sh: l && r ? Math.abs(l.x - r.x) / 2 : 0.18, hip: a && b ? Math.abs(a.x - b.x) / 2 : 0.1 }; }

  connect(part, p0, pp0, e0) {
    const { world, k } = this, raw = world.impulseJoints.raw; const a1 = p0.clone().sub(pp0).multiplyScalar(k), a2 = V(); const dir = e0 ? e0.clone().sub(p0).normalize() : V(0, -1, 0); let jd;
    if (part.kind === 'knee' || part.kind === 'elbow') { const ax = part.kind === 'knee' ? V(1, 0, 0) : V().crossVectors(dir, V(0, 0, 1)).normalize(); part.axes = [ax]; jd = RAPIER.JointData.revolute(a1, a2, ax); jd.limitsEnabled = true; jd.limits = [part.lim[0] * D, part.lim[1] * D]; const jn = part.joint = world.createImpulseJoint(jd, part.parent.rb, part.rb, true); jn.setContactsEnabled(false); part.jh = jn.handle; return; }
    const ax = part.kind === 'arm' ? dir : V(1, 0, 0); const M = RAPIER.JointAxesMask; jd = RAPIER.JointData.generic(a1, a2, ax, M.LinX | M.LinY | M.LinZ);
    const jn = part.joint = world.createImpulseJoint(jd, part.parent.rb, part.rb, true); jn.setContactsEnabled(false); part.jh = jn.handle; part.ball = true; const A = RAPIER.JointAxis ? [RAPIER.JointAxis.AngX, RAPIER.JointAxis.AngY, RAPIER.JointAxis.AngZ] : [3, 4, 5]; part.lim.forEach((l, n) => raw.jointSetLimits(jn.handle, A[n], l[0] * D, l[1] * D));
  }

  /** Muscles: pull every joint toward `pose` (or the body's own pose now) with strength 0..1 */
  setTone(tone, k = 1) { this.tone = tone; this.toneK = k; const inv = Q(); for (const p of this.parts.values()) if (p.parent) { const a = p.parent.rb.rotation(), b = p.rb.rotation(); p.want = inv.set(a.x, a.y, a.z, a.w).invert().clone().multiply(new THREE.Quaternion(b.x, b.y, b.z, b.w)); } }
  /** Muscle torque as explicit damped springs. */
  muscles(dt) {
    const t = this.tone * this.toneK; if (t <= 0.001) return; const qa = Q(), qb = Q(), e = Q(), ax = V(), w = V(); const cube = this.k ** 5;
    for (const p of this.parts.values()) {
      if (!p.parent) continue; const a = p.parent.rb.rotation(), b = p.rb.rotation(); qa.set(a.x, a.y, a.z, a.w); qb.set(b.x, b.y, b.z, b.w); e.copy(qa).multiply(p.want).multiply(qb.invert()); if (e.w < 0) e.set(-e.x, -e.y, -e.z, -e.w);
      const s = Math.sqrt(Math.max(0, 1 - e.w * e.w)); ax.set(e.x, e.y, e.z); const ang = 2 * Math.acos(Math.min(1, e.w)); if (s > 1e-4) ax.multiplyScalar(ang / s); else ax.multiplyScalar(2);
      const va = p.parent.rb.angvel(), vb = p.rb.angvel(); w.set(va.x - vb.x, va.y - vb.y, va.z - vb.z); const leg = /Thigh|Calf|Foot/.test(p.j) ? 0.45 : 1, st = p.mass * 14 * t * cube * leg, da = p.mass * 0.5 * t * cube; ax.multiplyScalar(st).addScaledVector(w, da).clampLength(0, p.mass * 16 * cube).multiplyScalar(dt); p.rb.applyTorqueImpulse(ax, true); p.parent.rb.applyTorqueImpulse(ax.multiplyScalar(-1), true);
    }
  }
  push(joint, v) { const p = this.parts.get(joint) || this.parts.get('chest') || this.parts.get('hips'); const total = joint ? 1 : 0; for (const q of this.parts.values()) { const m = q.rb.mass(), k = q === p ? 1.6 : total ? 0.55 : 1; q.rb.applyImpulse({ x: v.x * m * k, y: v.y * m * k, z: v.z * m * k }, true); } }
  nearest(o, d) { let best = null, bd = 0.22 * this.k; for (const p of this.parts.values()) { const c = p.col.translation(), v = V(c.x, c.y, c.z).sub(o), t = v.dot(d), e = v.addScaledVector(d, -t).length(); if (t > 0 && e < bd) { bd = e; best = p; best.depth = t; } } return best; }

  /** Writes the simulated pose into the actor's bones (world -> local). */
  apply() {
    const a = this.actor, rig = a.rig, B = a.bones; const world = new Map(); const q = Q(), pinv = Q();
    for (const p of this.parts.values()) { const r = p.rb.rotation(); world.set(p.i, new THREE.Quaternion(r.x, r.y, r.z, r.w).multiply(p.rest0)); }
    const hp = this.parts.get('hips'); if (hp) { const t = hp.rb.translation(); const b = B[hp.i]; b.parent.updateWorldMatrix(true, false); b.position.copy(b.parent.worldToLocal(V(t.x, t.y, t.z))); }
    for (let i = 0; i < B.length; i++) { const w = world.get(i); if (w) { B[i].parent.getWorldQuaternion(pinv).invert(); B[i].quaternion.copy(q.multiplyQuaternions(pinv, w)).normalize(); } B[i].updateWorldMatrix(false, false); }
    a.root.updateMatrixWorld(true);
  }
  energy() { let e = 0; for (const p of this.parts.values()) { const v = p.rb.linvel(); e = Math.max(e, Math.hypot(v.x, v.y, v.z)); } return e; }
  remove() { for (const p of this.parts.values()) this.world.removeRigidBody(p.rb); this.parts.clear(); }
}

export function makeWorld(stage, at, props = [], g = 9.81, R = 7) {
  const w = new RAPIER.World({ x: 0, y: -g, z: 0 }); w.timestep = 1 / 120; w.numSolverIterations = 8; const add = (d) => w.createCollider(d.setFriction(0.9).setCollisionGroups((0x0001 << 16) | 0xffff));
  const tri = stage.collectTriangles(at, R, props); const n = tri.length / 3;
  if (n) { const ix = new Uint32Array(n); for (let i = 0; i < n; i++) ix[i] = i; add(RAPIER.ColliderDesc.trimesh(tri, ix)); }
  // a solid slab below the floor catches anything that slips through thin geometry
  const f = stage.ground(at.x, at.z); if (!n || stage.place.kind !== 'village') add(RAPIER.ColliderDesc.cuboid(60, 1, 60).setTranslation(at.x, (n ? Math.min(f, stage.floor) - 0.02 : f) - 1, at.z));
  return w;
}

/** Runs the fall for one timeline block and returns it as a normal motion clip. */
export async function bakeRagdoll(actor, block, stage, ctx, props) {
  await initPhysics(); const t0 = block.t0, dt = 1 / 30, h = 1 / 120; const rig = actor.rig, hips = rig.jointIndex.get('hips'); const pose = (t) => { actor.update(t, ctx); actor.root.updateMatrixWorld(true); const m = new Map(); for (const [j, i] of rig.jointIndex) m.set(j, [V().setFromMatrixPosition(actor.bones[i].matrixWorld), actor.bones[i].getWorldQuaternion(Q())]); return m; };
  const a = pose(Math.max(0, t0 - dt)), b = pose(t0 - 1e-4); const step = Math.min(dt, t0) || dt;
  const vel = (j) => { const jj = j === 'chest' && !a.has('chest') ? 'spine' : j; if (t0 <= 0 || !a.has(jj)) return null; const [p, q] = a.get(jj), [p2, q2] = b.get(jj); const l = p2.clone().sub(p).divideScalar(step).clampLength(0, 9), e = q2.clone().multiply(q.clone().invert()); if (e.w < 0) e.set(-e.x, -e.y, -e.z, -e.w); const an = V(e.x, e.y, e.z).multiplyScalar(2 / step).clampLength(0, 14); return { lin: l, ang: an }; };
  const start = actor.root.position.clone(), yaw = actor.state.yaw; const world = makeWorld(stage, start, props, 9.81 * (block.gravity ?? 1)); const doll = new Ragdoll(world, actor, { vel, tone: block.tone ?? 0.3 });
  const P = block.push || [0, 0, 0]; doll.push(block.part, V(P[0], P[1], P[2]).applyAxisAngle(V(0, 1, 0), yaw));
  const n = Math.max(2, Math.round(block.dur * 30) + 1), clip = new BakedClip('@phys', rig, n, 30, (n - 1) / 30); clip.hasRoot = true; clip.loop = false; const inv = Q().setFromAxisAngle(V(0, 1, 0), -yaw), v = V(), N = rig.bones.length * 4, k = actor.data.scale || 1, Fi = rig.frame.clone().invert(); const toRig = rig.worldP[hips];
  for (let f = 0; f < n; f++) {
    actor.root.position.copy(start); actor.root.updateMatrixWorld(true); doll.apply(); actor.bones.forEach((o, i) => o.quaternion.toArray(clip.q, f * N + i * 4));
    const w = V().setFromMatrixPosition(actor.bones[hips].matrixWorld); v.copy(w).sub(start).applyQuaternion(inv); const base = v.clone(); // travel in the actor's own frame
    clip.root[f * 3] = base.x - toRig.x * k; clip.root[f * 3 + 1] = base.z - toRig.z * k; const gy = actor.groundAt(start.x + (clip.root[f * 3] * Math.cos(yaw) + clip.root[f * 3 + 1] * Math.sin(yaw)), start.z + (-clip.root[f * 3] * Math.sin(yaw) + clip.root[f * 3 + 1] * Math.cos(yaw)), ctx);
    v.set(0, (w.y - gy) / k - toRig.y, 0).applyQuaternion(Fi).toArray(clip.hip, f * 3);
    if (f < n - 1) { doll.toneK = Math.max(0, 1 - (f * dt) / (block.relax ?? 0.9)); for (let s = 0; s < 4; s++) { doll.muscles(h); world.step(); } }
  }
  const L = (n - 1) * 3; clip.travel = [clip.root[L], 0, clip.root[L + 1]]; world.free(); return clip;
}
export { RAPIER };
