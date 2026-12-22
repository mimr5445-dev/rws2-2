// A character in the scene. `update(t)` puts every bone, face shape and the
// root exactly where the timeline says they are at time t.
import * as THREE from 'three';
import { instantiate, loadCharacter, ensureClip, getBaked } from './assets.js';
import { SIDES, limitFor } from './rig.js';
import { solveActor, smooth, keyAt } from './solve.js';
import { EXPR, VISEMES, morphTable } from './face.js';
import { CLIPS } from './catalog.js';

const V = () => new THREE.Vector3(), Q = () => new THREE.Quaternion();
const _v = V(), _v2 = V(), _v3 = V(), _q = Q(), _q2 = Q(), _q3 = Q(), Y = new THREE.Vector3(0, 1, 0);
const hash = (n) => { const s = Math.sin(n * 127.1 + 311.7) * 43758.5453; return s - Math.floor(s); };

export const newActor = (id, model, info, place) => ({
  id, kind: 'char', model, name: info?.name || 'شخصية', female: !!info?.female, start: { x: place[0], z: place[1], yaw: place[2] || 0 }, y: 0, scale: 1,
  idle: 'idle', footIK: true, breathe: 1, seed: Math.floor(Math.random() * 1000) / 10,
  moves: [], blocks: [], poses: [], looks: [], faces: [], speech: [], reach: [],
});

export class Actor {
  static async create(data, stage) {
    const tpl = await loadCharacter(data.model);
    const a = new Actor(data, tpl, stage); await a.prepare(); return a;
  }
  constructor(data, tpl, stage) {
    this.data = data; this.tpl = tpl; this.stage = stage; this.rig = tpl.rig;
    const i = instantiate(tpl); this.bones = i.bones;
    this.root = new THREE.Group(); this.root.name = 'actor'; this.root.userData.actor = data.id; this.root.add(i.root); this.inner = i.root;
    this.n = this.bones.length; this.qa = new Float32Array(this.n * 4); this.qb = new Float32Array(this.n * 4); this.ha = [0, 0, 0]; this.hb = [0, 0, 0];
    this.morph = morphTable(i.root); this.weights = new Map();
    const J = this.rig.jointIndex; this.J = J; this.hips = J.get('hips');
    this.upper = new Float32Array(this.n);
    const up0 = J.get('spine'), up1 = J.get('chest') ?? up0;
    for (let k = 0; k < this.n; k++) { let w = 0; for (let p = k; p >= 0; p = this.rig.parent[p]) { if (p === up1) { w = 1; break; } if (p === up0) { w = 0.5; break; } } this.upper[k] = w; }
    // hip offsets come in the canonical frame; bring them to the hips' parent
    if (this.hips !== undefined) {
      const p = this.rig.parent[this.hips]; const pq = p < 0 ? Q() : this.rig.worldQ[p]; this.hipToParent = pq.clone().invert().multiply(this.rig.frame); this.hipScale = 1 / (p < 0 ? 1 : this.rig.worldS[p] || 1);
    }
    this.foot = SIDES.map((s) => ({ t: J.get(s + 'Thigh'), c: J.get(s + 'Calf'), f: J.get(s + 'Foot'), rest: this.rig.P(s + 'Foot')?.y ?? 0.08 })).filter((f) => f.t !== undefined && f.c !== undefined && f.f !== undefined);
    // local direction the face looks in, in head space
    const h = J.get('head'); if (h !== undefined) this.faceDir = new THREE.Vector3(0, 0, 1).applyQuaternion(this.rig.frame).applyQuaternion(this.rig.worldQ[h].clone().invert());
    this.eyes = SIDES.map((s) => J.get(s + 'Eye')).filter((x) => x !== undefined).map((i2) => ({ i: i2, dir: new THREE.Vector3(0, 0, 1).applyQuaternion(this.rig.frame).applyQuaternion(this.rig.worldQ[i2].clone().invert()) }));
    this.blinkAt = -1; this.phys = new Map(); this.state = { x: 0, z: 0, yaw: 0, y: 0 };
  }

  /** Loads every motion the timeline uses, then rebuilds the solved timeline. */
  async prepare() {
    const d = this.data, need = new Set([d.idle || 'idle']);
    for (const b of d.blocks) if (b.clip !== '@phys') need.add(b.clip);
    if (d.moves.length) { for (const m of d.moves) if (m.gait && m.gait !== 'auto') need.add(m.gait); for (const g of this.gaitsNeeded()) need.add(g); }
    await Promise.all([...need].map((n) => ensureClip(this.tpl, n).catch((e) => console.warn('motion', n, e.message))));
    this.solve();
  }
  gaitsNeeded() {
    // solve once with a stub to learn the speeds, cheap and exact
    const out = new Set(['walk']); const s = solveActor({ ...this.data, female: this.tpl.female }, (n) => getBaked(this.tpl, n) || (CLIPS[n]?.cat === 'walk' ? { duration: 1, loop: true, stride: 1, stub: n, travel: [0, 0, 1], yaw: 0, rootAt: () => [0, 0, 0] } : null));
    for (const p of s.poses) if (p.src.k === 'loco') out.add(p.src.clip); return out;
  }
  solve() {
    const f = (n, b) => (n === '@phys' ? null : getBaked(this.tpl, n));
    const d = { ...this.data, female: this.tpl.female };
    // physics takes are clips of their own
    d.blocks = d.blocks.map((b) => (b.clip === '@phys' ? { ...b, clip: '@phys:' + b.id, orig: b } : b));
    this.solved = solveActor(d, (n) => (n.startsWith?.('@phys:') ? this.phys.get(n.slice(6)) || null : f(n)));
  }

  setMorph(n, w) { this.weights.set(n, Math.min(1, (this.weights.get(n) || 0) + w)); }

  update(t, ctx) {
    const d = this.data, S = this.solved; if (!S) return; this.t = t;
    // ---- root
    const r = S.rootAt(t); const st = this.state; st.x = r.x; st.z = r.z; st.yaw = r.yaw;
    st.y = this.groundAt(r.x, r.z, ctx);
    this.root.position.set(r.x, st.y, r.z); this.root.rotation.set(0, r.yaw, 0); this.root.scale.setScalar(d.scale || 1);
    // ---- body motion
    const L = S.layersAt(t); const N = this.n * 4, qa = this.qa, qb = this.qb; let physW = 0;
    if (!L.length) { for (let i = 0; i < this.n; i++) this.rig.restQ[i].toArray(qa, i * 4); this.ha[0] = this.ha[1] = this.ha[2] = 0; }
    L.forEach((l, k) => {
      if (l.src.b?.clip?.startsWith?.('@phys')) physW = k ? l.w : L[1] ? 1 - L[1].w : 1;
      if (!k) { l.c.sample(l.t, qa, this.ha); return; }
      l.c.sample(l.t, qb, this.hb); mix(qa, qb, l.w, N); for (let c = 0; c < 3; c++) this.ha[c] += (this.hb[c] - this.ha[c]) * l.w;
    });
    // ---- upper body layers (talk on the phone while walking, …)
    for (const b of d.blocks) if (b.upper && t >= b.t0 && t < b.t0 + b.dur) {
      const c = getBaked(this.tpl, b.clip); if (!c) continue; const e = b.fade ?? 0.35, w = smooth((t - b.t0) / e) * smooth((b.t0 + b.dur - t) / e);
      let x = (t - b.t0) * (b.speed || 1) + (b.offset || 0); x = c.loop ? x % c.duration : Math.min(x, c.duration); c.sample(x, qb, this.hb); mix(qa, qb, w, N, this.upper);
    }
    // ---- director's pose keys, added on top
    const B = this.bones;
    for (let i = 0; i < this.n; i++) B[i].quaternion.fromArray(qa, i * 4);
    if (d.poses.length) for (const [j, q] of this.poseAt(t)) { const i = this.J.get(j); if (i !== undefined) B[i].quaternion.multiply(_q.fromArray(q).normalize()); }
    if (this.live) for (const [i, q] of this.live) B[i].quaternion.multiply(q); // while dragging a joint
    if (this.hips !== undefined) { _v.fromArray(this.ha).applyQuaternion(this.hipToParent).multiplyScalar(this.hipScale); B[this.hips].position.copy(this.rig.restP[this.hips]).add(_v); }
    this.root.updateMatrixWorld(true);
    if (d.footIK !== false && !physW && d.ground !== false && ctx.uneven) this.plantFeet(ctx, st.y);
    this.reachFor(t, ctx); this.lookAt(t, ctx, physW); this.face(t, ctx, physW);
  }

  groundAt(x, z, ctx) { const d = this.data; return (d.ground === false ? ctx.floor || 0 : ctx.ground(x, z) ?? ctx.floor ?? 0) + (d.y || 0); }

  poseAt(t) {
    const out = new Map(); const byJ = new Map();
    for (const k of this.data.poses) for (const j in k.bones) { if (!byJ.has(j)) byJ.set(j, []); byJ.get(j).push({ t: k.t, q: k.bones[j], hold: k.hold }); }
    for (const [j, K] of byJ) {
      K.sort((a, b) => a.t - b.t); let q;
      if (t <= K[0].t) { const w = smooth(1 - (K[0].t - t) / 0.5); q = _q2.set(0, 0, 0, 1).slerp(_q.fromArray(K[0].q), w).toArray(); }
      else if (t >= K[K.length - 1].t) q = K[K.length - 1].q;
      else { let i = 1; while (K[i].t < t) i++; q = _q2.fromArray(K[i - 1].q).slerp(_q.fromArray(K[i].q), smooth((t - K[i - 1].t) / (K[i].t - K[i - 1].t))).toArray(); }
      out.set(j, q);
    }
    return out;
  }

  // Rotates bone i by a world-space rotation and refreshes its children.
  spin(i, qWorld) {
    const b = this.bones[i]; b.parent.getWorldQuaternion(_q3); b.quaternion.premultiply(_q3).premultiply(qWorld).premultiply(_q3.invert()).normalize(); b.updateMatrixWorld(true);
  }

  /** Two-bone solve: puts the end joint at `target`. */
  limb(a, b, c, target, keep = true) {
    const A = this.bones[a], Bn = this.bones[b], C = this.bones[c]; const pa = V().setFromMatrixPosition(A.matrixWorld), pb = V().setFromMatrixPosition(Bn.matrixWorld), pc = V().setFromMatrixPosition(C.matrixWorld);
    const cq = keep ? C.getWorldQuaternion(Q()) : null; const l1 = pa.distanceTo(pb), l2 = pb.distanceTo(pc); const D = Math.min(pa.distanceTo(target), (l1 + l2) * 0.999), D0 = pa.distanceTo(pc);
    // bend at the middle joint
    const ang = (x) => Math.acos(THREE.MathUtils.clamp((l1 * l1 + l2 * l2 - x * x) / (2 * l1 * l2), -1, 1)); const da = ang(D) - ang(D0);
    const ax = V().crossVectors(_v.subVectors(pa, pb), _v2.subVectors(pc, pb)); if (ax.lengthSq() < 1e-8) ax.set(1, 0, 0).applyQuaternion(this.root.quaternion); ax.normalize();
    this.spin(b, _q.setFromAxisAngle(ax, da)); pc.setFromMatrixPosition(C.matrixWorld);
    this.spin(a, _q.setFromUnitVectors(_v.subVectors(pc, pa).normalize(), _v2.subVectors(target, pa).normalize()));
    if (cq) { C.parent.getWorldQuaternion(_q3); C.quaternion.copy(_q3.invert().multiply(cq)); C.updateMatrixWorld(true); }
  }

  plantFeet(ctx, rootY) {
    let low = 0; const F = this.foot; if (F.length < 2) return; const k = this.data.scale || 1;
    for (const f of F) { f.p = V().setFromMatrixPosition(this.bones[f.f].matrixWorld); const g = ctx.ground(f.p.x, f.p.z); f.d = g == null ? 0 : g + (this.data.y || 0) - rootY; if (Math.abs(f.d) > 0.45) f.d = 0; const lift = (f.p.y - rootY) / k - f.rest; f.w = 1 - THREE.MathUtils.clamp(lift / 0.35, 0, 1) * 0.6; f.o = f.d * f.w; low = Math.min(low, f.o); }
    if (F.every((f) => Math.abs(f.o) < 0.004)) return;
    const h = this.bones[this.hips]; h.position.addScaledVector(_v.set(0, low, 0).applyQuaternion(this.root.quaternion.clone().invert()).applyQuaternion(this.hipToParent), this.hipScale / k); h.updateMatrixWorld(true);
    for (const f of F) { f.p.y += f.o; this.limb(f.t, f.c, f.f, f.p); }
  }

  reachFor(t, ctx) {
    for (const r of this.data.reach) { if (t < r.t0 || t > r.t0 + r.dur) continue; const p = ctx.point(r.target, this); if (!p) continue; const w = smooth((t - r.t0) / 0.5) * smooth((r.t0 + r.dur - t) / 0.5); const s = r.side, a = this.J.get(s + 'UpperArm'), b = this.J.get(s + 'LowerArm'), c = this.J.get(s + 'Hand'); if (c === undefined) continue; const cur = V().setFromMatrixPosition(this.bones[c].matrixWorld); this.limb(a, b, c, cur.lerp(p, w), false); }
  }

  lookAt(t, ctx, physW) {
    const h = this.J.get('head'); if (h === undefined || physW > 0.5) return; const neck = this.J.get('neck');
    let w = 0, p = null;
    for (const l of this.data.looks) if (t >= l.t0 && t < l.t0 + l.dur) { const q = ctx.point(l.target, this); if (q) { p = q; w = smooth((t - l.t0) / 0.45) * smooth((l.t0 + l.dur - t) / 0.45) * (l.w ?? 1); } }
    if (p && w > 0) {
      const turn = (i, dir, share, max) => {
        const b = this.bones[i]; const o = V().setFromMatrixPosition(b.matrixWorld); if (i === neck) o.setFromMatrixPosition(this.bones[h].matrixWorld);
        const now = dir.clone().applyQuaternion(b.getWorldQuaternion(_q2)).normalize(), want = p.clone().sub(o); if (want.lengthSq() < 0.01) return; want.normalize();
        const ang = now.angleTo(want); if (ang < 1e-3) return; const ax = V().crossVectors(now, want); if (ax.lengthSq() < 1e-8) return; this.spin(i, _q.setFromAxisAngle(ax.normalize(), Math.min(ang, max) * share * w));
      };
      const nd = neck === undefined ? null : new THREE.Vector3(0, 0, 1).applyQuaternion(this.rig.frame).applyQuaternion(this.rig.worldQ[neck].clone().invert());
      if (nd) turn(neck, nd, 0.4, 1.1); turn(h, this.faceDir, 0.75, 0.95); for (const e of this.eyes) turn(e.i, e.dir, 1, 0.42);
    } else if (this.eyes.length) { // small deterministic eye movements keep the face alive
      const k = Math.floor(t * 0.9 + (this.data.seed || 0)), x = (hash(k) - 0.5) * 0.22, y = (hash(k + 0.5) - 0.5) * 0.1, u = smooth((((t * 0.9 + (this.data.seed || 0)) % 1) / 0.12)); const x0 = (hash(k - 1) - 0.5) * 0.22, y0 = (hash(k - 0.5) - 0.5) * 0.1;
      _q2.copy(this.root.quaternion); const ax = _v.set(1, 0, 0).applyQuaternion(_q2); const q = Q().setFromAxisAngle(Y, x0 + (x - x0) * u).multiply(Q().setFromAxisAngle(ax, y0 + (y - y0) * u)); for (const e of this.eyes) this.spin(e.i, q);
    }
  }

  face(t, ctx, physW) {
    if (!this.morph.size) return; const W = this.weights; for (const k of W.keys()) W.set(k, 0); const d = this.data;
    for (const f of d.faces) { const e = f.fade ?? 0.35; if (t < f.t0 || t > f.t0 + f.dur) continue; const w = smooth((t - f.t0) / e) * smooth((f.t0 + f.dur - t) / e) * (f.w ?? 1); const T = f.shapes || EXPR[f.expr]; for (const k in T) this.setMorph(k, T[k] * w); }
    // speech
    for (const s of d.speech) { if (t < s.t0 || t > s.t0 + s.dur || !s.vis?.length) continue; const x = t - s.t0; let i = 0; while (i + 1 < s.vis.length && s.vis[i + 1][0] <= x) i++; const a = s.vis[i], b = s.vis[i + 1] || [s.dur, 0, 0]; const k = smooth((x - a[0]) / Math.max(0.03, b[0] - a[0])); this.setMorph(VISEMES[a[1]], a[2] * (1 - k)); this.setMorph(VISEMES[b[1]], b[2] * k); }
    // blinking: one blink in every ~3.4 s window, at a time that depends on the window only
    const seed = d.seed || 0, win = 3.4, n = Math.floor((t + seed) / win), at = n * win - seed + hash(n + seed) * (win - 0.4), x = (t - at) / 0.17; let bl = x > 0 && x < 1 ? Math.sin(x * Math.PI) : 0; if (d.eyesClosed || physW > 0.5) bl = Math.max(bl, d.eyesClosed ? 1 : 0.75);
    if (bl) { this.setMorph('EyeBlinkLeft', bl); this.setMorph('EyeBlinkRight', bl); }
    if (this.liveFace) for (const k in this.liveFace) this.setMorph(k, this.liveFace[k]);
    for (const [k, w] of W) { const T = this.morph.get(k); if (T) for (const [m, i] of T) m.morphTargetInfluences[i] = w; }
  }

  /** World position of a joint. */
  joint(j, out = V()) { const i = this.J.get(j) ?? this.J.get('head') ?? this.hips; return i === undefined ? out.copy(this.root.position).setY(this.root.position.y + 1.5) : out.setFromMatrixPosition(this.bones[i].matrixWorld); }
  get headTop() { return (this.rig.height || 1.5) * (this.data.scale || 1); }
  dispose() { this.root.removeFromParent(); this.root.traverse((o) => o.skeleton?.dispose?.()); }
}

function mix(a, b, w, N, mask) {
  for (let i = 0, j = 0; i < N; i += 4, j++) {
    const k = mask ? w * mask[j] : w; if (!k) continue; const s = a[i] * b[i] + a[i + 1] * b[i + 1] + a[i + 2] * b[i + 2] + a[i + 3] * b[i + 3] < 0 ? -k : k, r = 1 - k;
    const x = a[i] * r + b[i] * s, y = a[i + 1] * r + b[i + 1] * s, z = a[i + 2] * r + b[i + 2] * s, v = a[i + 3] * r + b[i + 3] * s, l = 1 / (Math.hypot(x, y, z, v) || 1); a[i] = x * l; a[i + 1] = y * l; a[i + 2] = z * l; a[i + 3] = v * l;
  }
}
export { limitFor, keyAt };
