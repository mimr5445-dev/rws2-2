// physics.js — smart-bone dynamics: verlet spring chains (hair/cloth/tails), ragdoll, gravity & wind
import * as THREE from 'three';

const _v1 = new THREE.Vector3();
const _v2 = new THREE.Vector3();
const _v3 = new THREE.Vector3();
const _q1 = new THREE.Quaternion();
const _q2 = new THREE.Quaternion();
const _m1 = new THREE.Matrix4();

function worldPos(obj, out = new THREE.Vector3()) {
  obj.updateWorldMatrix(true, false);
  return out.setFromMatrixPosition(obj.matrixWorld);
}

/** Rotate `bone` in world space so its animated direction maps to `desiredDir` */
function aimBone(bone, curDir, desiredDir) {
  if (curDir.lengthSq() < 1e-10 || desiredDir.lengthSq() < 1e-10) return;
  curDir.normalize();
  desiredDir.normalize();
  if (curDir.dot(desiredDir) > 0.99999) return;
  _q1.setFromUnitVectors(curDir, desiredDir); // world-space delta
  // world quat after delta: q' = delta * q_world
  bone.getWorldQuaternion(_q2);
  _q2.premultiply(_q1);
  // convert to local: q_local = parentWorld^-1 * q_world'
  if (bone.parent) {
    bone.parent.getWorldQuaternion(_q1);
    _q1.invert();
    _q2.premultiply(_q1);
  }
  bone.quaternion.copy(_q2);
  bone.updateWorldMatrix(false, true);
}

/* ============================ Spring chain ============================ */

export class SpringChain {
  constructor(actor, boneNames, opts = {}) {
    this.actor = actor;
    this.bones = boneNames.map((n) => actor.boneByName.get(n.toLowerCase())).filter(Boolean);
    if (this.bones.length < 2) this.bones = actor.bones.slice(0, Math.max(2, Math.min(6, actor.bones.length)));
    this.stiffness = opts.stiffness ?? 0.35;
    this.damping = opts.damping ?? 0.12;
    this.gravityScale = opts.gravityScale ?? 1;
    this.particles = [];
    this.restLengths = [];
    this.#init();
  }

  #init() {
    this.particles = this.bones.map((b) => {
      const p = worldPos(b);
      return { pos: p.clone(), prev: p.clone(), rest: p.clone() };
    });
    this.restLengths = [];
    for (let i = 0; i < this.particles.length - 1; i++) {
      this.restLengths.push(this.particles[i].pos.distanceTo(this.particles[i + 1].pos));
    }
    // tail rest length for the leaf
    const last = this.particles.length - 1;
    if (last >= 1) {
      this.tailLength = this.particles[last].pos.distanceTo(this.particles[last - 1].pos) * 0.9;
    } else this.tailLength = 0.05;
  }

  reset() {
    this.#init();
  }

  update(dt, world) {
    const { gravity, wind, windTime } = world.params;
    const g = gravity * this.gravityScale;
    // integrate interior particles (skip the root bone — it follows the animation)
    for (let i = 1; i < this.particles.length; i++) {
      const p = this.particles[i];
      // animated (target) position for stiffness pull
      const target = worldPos(this.bones[i]);
      _v1.copy(p.pos).sub(p.prev).multiplyScalar(1 - this.damping); // inertia
      p.prev.copy(p.pos);
      p.pos.add(_v1);
      // forces
      p.pos.y += g * dt * dt;
      if (wind !== 0) {
        const w = Math.sin(windTime * 1.7 + i * 0.6) * 0.5 + 0.5;
        p.pos.x += Math.cos(windTime * 0.9) * wind * 0.0012 * (0.5 + w);
        p.pos.z += Math.sin(windTime * 1.3) * wind * 0.0012 * (0.5 + w);
      }
      // spring toward animated pose
      _v2.copy(target).sub(p.pos).multiplyScalar(this.stiffness);
      p.pos.add(_v2);
    }
    // keep the root glued to the animated bone
    const rootTarget = worldPos(this.bones[0]);
    this.particles[0].pos.copy(rootTarget);
    this.particles[0].prev.copy(rootTarget);

    // length constraints (2 iterations)
    for (let it = 0; it < 2; it++) {
      for (let i = 0; i < this.particles.length - 1; i++) {
        const a = this.particles[i];
        const b = this.particles[i + 1];
        _v1.copy(b.pos).sub(a.pos);
        const d = _v1.length() || 1e-6;
        const diff = (d - this.restLengths[i]) / d;
        if (i === 0) b.pos.addScaledVector(_v1, -diff);
        else {
          a.pos.addScaledVector(_v1, diff * 0.5);
          b.pos.addScaledVector(_v1, -diff * 0.5);
        }
      }
    }

    // ground collision for particles
    for (let i = 1; i < this.particles.length; i++) {
      const p = this.particles[i];
      if (p.pos.y < world.params.groundY + 0.01) {
        p.pos.y = world.params.groundY + 0.01;
      }
    }

    // orient bones: each bone aims from its particle toward the next particle
    for (let i = 0; i < this.bones.length; i++) {
      const bone = this.bones[i];
      const pNow = this.particles[i];
      const pNext = this.particles[i + 1] || null;
      const childBone = this.bones[i + 1] || null;

      let desiredDir;
      if (pNext) {
        desiredDir = _v1.copy(pNext.pos).sub(pNow.pos);
      } else {
        // leaf: continue direction of the previous segment
        const pPrev = this.particles[i - 1];
        desiredDir = _v1.copy(pNow.pos).sub(pPrev.pos);
      }
      // animated direction (from animation state)
      let curDir;
      if (childBone) {
        curDir = _v2.copy(worldPos(childBone)).sub(worldPos(bone));
      } else if (this.bones[i - 1]) {
        curDir = _v2.copy(worldPos(bone)).sub(worldPos(this.bones[i - 1]));
      } else {
        continue;
      }
      aimBone(bone, curDir, desiredDir);
    }
  }
}

/* ============================ Ragdoll ============================ */

const RAGDOLL_PAIRS = [
  ['hips', 'chest'], ['chest', 'head'],
  ['hips', 'kneeL'], ['kneeL', 'footL'],
  ['hips', 'kneeR'], ['kneeR', 'footR'],
  ['chest', 'elbowL'], ['elbowL', 'handL'],
  ['chest', 'elbowR'], ['elbowR', 'handR'],
  ['hips', 'head'], // stabilizer
];

export class Ragdoll {
  constructor(actor) {
    this.actor = actor;
    this.points = new Map(); // key -> {pos, prev, bone, radius}
    this.links = [];
    this.#build();
    this.active = true;
    this.restQuats = new Map();
    for (const [, p] of this.points) this.restQuats.set(p.bone, p.bone.quaternion.clone());
    actor.snapshotPose();
    actor.stopAll(0.1);
    actor.mixer.timeScale = 0;
  }

  #pick(key) {
    const a = this.actor;
    const hints = a.chainHints;
    const find = (re) => a.findBone(re);
    switch (key) {
      case 'hips': return find(/hips|pelvis|spine_?0?1?$|root/i) || a.bones[0];
      case 'chest': return find(/spine_?0?2?|chest|torso/i) || find(/spine/i) || a.bones[1];
      case 'head': return find(/head|neck|skull/i);
      case 'kneeL': {
        const c = hints.find((h) => h.id === 'leg-l');
        return c ? a.boneByName.get(c.mid.toLowerCase()) : find(/leftleg|leg_l|shin_l|l_shin|knee_l/i);
      }
      case 'footL': {
        const c = hints.find((h) => h.id === 'leg-l');
        return c ? a.boneByName.get(c.end.toLowerCase()) : find(/leftfoot|foot_l|l_foot/i);
      }
      case 'kneeR': {
        const c = hints.find((h) => h.id === 'leg-r');
        return c ? a.boneByName.get(c.mid.toLowerCase()) : find(/rightleg|leg_r|shin_r|r_shin|knee_r/i);
      }
      case 'footR': {
        const c = hints.find((h) => h.id === 'leg-r');
        return c ? a.boneByName.get(c.end.toLowerCase()) : find(/rightfoot|foot_r|r_foot/i);
      }
      case 'elbowL': {
        const c = hints.find((h) => h.id === 'arm-l');
        return c ? a.boneByName.get(c.mid.toLowerCase()) : find(/leftforearm|forearm_l|l_forearm|elbow_l/i);
      }
      case 'handL': {
        const c = hints.find((h) => h.id === 'arm-l');
        return c ? a.boneByName.get(c.end.toLowerCase()) : find(/lefthand|hand_l|l_hand/i);
      }
      case 'elbowR': {
        const c = hints.find((h) => h.id === 'arm-r');
        return c ? a.boneByName.get(c.mid.toLowerCase()) : find(/rightforearm|forearm_r|r_forearm|elbow_r/i);
      }
      case 'handR': {
        const c = hints.find((h) => h.id === 'arm-r');
        return c ? a.boneByName.get(c.end.toLowerCase()) : find(/righthand|hand_r|r_hand/i);
      }
      default: return null;
    }
  }

  #build() {
    for (const [a, b] of RAGDOLL_PAIRS) {
      if (this.points.has(a) && this.points.has(b)) {
        const pa = this.points.get(a);
        const pb = this.points.get(b);
        this.links.push({ a: pa, b: pb, len: pa.pos.distanceTo(pb.pos) });
        continue;
      }
      const boneA = this.#pick(a);
      const boneB = this.#pick(b);
      if (!boneA || !boneB || boneA === boneB) continue;
      const pa = this.points.get(a) || { pos: worldPos(boneA), prev: worldPos(boneA), bone: boneA, radius: 0.09, key: a };
      const pb = this.points.get(b) || { pos: worldPos(boneB), prev: worldPos(boneB), bone: boneB, radius: 0.07, key: b };
      this.points.set(a, pa);
      this.points.set(b, pb);
      this.links.push({ a: pa, b: pb, len: pa.pos.distanceTo(pb.pos) });
    }
  }

  update(dt, world) {
    const { gravity, groundY } = world.params;
    const damp = 0.985;
    for (const [, p] of this.points) {
      _v1.copy(p.pos).sub(p.prev).multiplyScalar(damp);
      p.prev.copy(p.pos);
      p.pos.add(_v1);
      p.pos.y += gravity * dt * dt;
    }
    for (let it = 0; it < 4; it++) {
      for (const l of this.links) {
        _v1.copy(l.b.pos).sub(l.a.pos);
        const d = _v1.length() || 1e-6;
        const diff = (d - l.len) / d;
        _v1.multiplyScalar(diff * 0.5);
        l.a.pos.add(_v1);
        l.b.pos.add(_v1.clone().negate());
      }
      // ground
      for (const [, p] of this.points) {
        const minY = groundY + p.radius * 0.5;
        if (p.pos.y < minY) {
          p.pos.y = minY;
          // friction
          p.prev.x += (p.pos.x - p.prev.x) * 0.25;
          p.prev.z += (p.pos.z - p.prev.z) * 0.25;
        }
      }
    }
    // orient bones toward their link children
    for (const l of this.links) {
      const bone = l.a.bone;
      const childBone = l.b.bone;
      const curDir = _v1.copy(worldPos(childBone)).sub(worldPos(bone));
      const desiredDir = _v2.copy(l.b.pos).sub(l.a.pos);
      aimBone(bone, curDir, desiredDir);
    }
  }

  restore() {
    this.actor.mixer.timeScale = 1;
    this.actor.restorePose();
    this.active = false;
  }
}

/* ============================ World ============================ */

export class PhysicsWorld {
  constructor() {
    this.params = {
      gravity: -9.8,
      wind: 0,
      stiffness: 0.35,
      damping: 0.12,
      groundY: 0,
    };
    this.windTime = 0;
    this.chains = []; // {chain, actor}
    this.ragdolls = new Map(); // actor -> Ragdoll
  }

  setGravity(v) { this.params.gravity = v; }
  setWind(v) { this.params.wind = v; }
  setStiffness(v) {
    this.params.stiffness = v;
    for (const c of this.chains) c.chain.stiffness = v;
  }
  setDamping(v) {
    this.params.damping = v;
    for (const c of this.chains) c.chain.damping = v;
  }

  addSpringChain(actor, boneNames, opts = {}) {
    const chain = new SpringChain(actor, boneNames, {
      stiffness: this.params.stiffness,
      damping: this.params.damping,
      ...opts,
    });
    const entry = { chain, actor };
    this.chains.push(entry);
    actor.springChains.push(entry);
    return entry;
  }

  removeChainsOf(actor) {
    this.chains = this.chains.filter((c) => c.actor !== actor);
    actor.springChains = [];
  }

  clearChains() {
    for (const c of this.chains) c.actor.springChains = [];
    this.chains = [];
  }

  toggleRagdoll(actor) {
    if (this.ragdolls.has(actor)) {
      this.ragdolls.get(actor).restore();
      this.ragdolls.delete(actor);
      return false;
    }
    this.ragdolls.set(actor, new Ragdoll(actor));
    return true;
  }

  update(dt) {
    this.windTime += dt;
    for (const { chain, actor } of this.chains) {
      if (this.ragdolls.has(actor)) continue;
      chain.update(dt, this);
    }
    for (const [, rag] of this.ragdolls) {
      rag.update(dt, this);
    }
  }
}
