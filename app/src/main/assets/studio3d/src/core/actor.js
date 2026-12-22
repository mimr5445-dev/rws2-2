// actor.js — Actor: wraps a loaded model with mixer, clips, skeleton, morphs, smart-bone metadata
import * as THREE from 'three';

const HIPS_RE = /hips|pelvis|root|spine_?0?1?|waist/i;
const HEAD_RE = /head|neck|skull/i;

export class Actor {
  constructor(scene, animations, opts = {}) {
    this.id = opts.id || `actor-${Math.random().toString(36).slice(2, 8)}`;
    this.name = opts.name || 'شخصية';
    this.kind = opts.kind || 'character';
    this.root = scene;
    this.model = scene;
    this.clips = animations || [];
    this.mixer = new THREE.AnimationMixer(scene);
    this.actions = new Map();
    this.currentAction = null;
    this.currentClip = null;
    this.timeScale = 1;
    this.rootMotion = false;
    this.prevRootPos = new THREE.Vector3();

    // Skeleton data
    this.bones = [];
    this.boneByName = new Map();
    scene.traverse((o) => {
      if (o.isBone) {
        this.bones.push(o);
        this.boneByName.set(o.name.toLowerCase(), o);
      }
    });
    this.skeletonHelpers = [];
    this.jointMarkers = null;

    // Morph targets
    this.morphs = new Map(); // name -> [{mesh, index}]
    scene.traverse((o) => {
      if ((o.isMesh || o.isSkinnedMesh) && o.morphTargetDictionary) {
        for (const [name, idx] of Object.entries(o.morphTargetDictionary)) {
          if (!this.morphs.has(name)) this.morphs.set(name, []);
          this.morphs.get(name).push({ mesh: o, index: idx });
        }
      }
    });

    // Smart-bone auto detection (Mixamo + common rigs)
    this.chainHints = this.#detectChains();

    // Dynamic state
    this.springChains = [];   // filled by physics.js
    this.ikChains = [];       // filled by ik.js
    this.ragdoll = null;
    this.poseSnapshot = null;
  }

  /* ---------------- animations ---------------- */

  getClipNames() {
    return this.clips.map((c, i) => c.name || `clip-${i}`);
  }

  getAction(name) {
    if (this.actions.has(name)) return this.actions.get(name);
    const clip = this.clips.find((c, i) => (c.name || `clip-${i}`) === name);
    if (!clip) return null;
    const action = this.mixer.clipAction(clip);
    this.actions.set(name, action);
    return action;
  }

  play(name, { fade = 0.35, loop = true, speed = null, resetTime = false } = {}) {
    const action = this.getAction(name);
    if (!action) return;
    action.reset();
    action.setLoop(loop ? THREE.LoopRepeat : THREE.LoopOnce, loop ? Infinity : 1);
    action.clampWhenFinished = !loop;
    action.timeScale = (speed ?? this.timeScale);
    action.enabled = true;
    action.setEffectiveWeight(1);
    if (this.currentAction && this.currentAction !== action && fade > 0) {
      this.currentAction.crossFadeTo(action, fade, true);
      action.play();
    } else {
      if (this.currentAction && this.currentAction !== action) this.currentAction.stop();
      action.play(resetTime ? 0 : action.time);
    }
    this.currentAction = action;
    this.currentClip = name;
  }

  stopAll(fade = 0.25) {
    if (this.currentAction) {
      if (fade > 0) {
        this.currentAction.fadeOut(fade);
      } else this.currentAction.stop();
    }
    this.currentAction = null;
    this.currentClip = null;
  }

  setTimeScale(t) {
    this.timeScale = t;
    if (this.currentAction) this.currentAction.timeScale = t;
  }

  pause(p) {
    this.mixer.timeScale = p ? 0 : 1;
  }

  update(dt) {
    if (this.rootMotion && this.currentAction) {
      const hips = this.findBone('hips') || this.bones[0];
      if (hips) {
        this.prevRootPos.copy(hips.position);
      }
    }
    this.mixer.update(dt);
    if (this.rootMotion && this.currentAction) {
      const hips = this.findBone('hips') || this.bones[0];
      if (hips) {
        // apply only XZ delta of the root bone to the actor root
        const delta = hips.position.clone().sub(this.prevRootPos);
        delta.y = 0;
        this.root.position.add(delta);
        hips.position.copy(this.prevRootPos);
      }
    }
  }

  /* ---------------- bones ---------------- */

  findBone(re) {
    if (typeof re === 'string') {
      const b = this.boneByName.get(re.toLowerCase());
      if (b) return b;
    }
    const rx = re instanceof RegExp ? re : new RegExp(re, 'i');
    for (const b of this.bones) if (rx.test(b.name)) return b;
    return null;
  }

  #detectChains() {
    const chains = [];
    const tryChain = (id, label, rootRe, midRe, endRe, poleHint) => {
      const root = this.findBone(rootRe);
      const mid = this.findBone(midRe);
      const end = this.findBone(endRe);
      if (root && mid && end && root !== mid && mid !== end) {
        chains.push({ id, label, root: root.name, mid: mid.name, end: end.name, poleHint });
      }
    };
    // Mixamo style: LeftArm/LeftForeArm/LeftHand, LeftUpLeg/LeftLeg/LeftFoot
    tryChain('arm-l', 'الذراع الأيسر', /left(arm|upperarm)|upperarm_l|l_upperarm|arm_l/i, /leftforearm|forearm_l|l_forearm/i, /lefthand|hand_l|l_hand/i, 'forward');
    tryChain('arm-r', 'الذراع الأيمن', /right(arm|upperarm)|upperarm_r|r_upperarm|arm_r/i, /rightforearm|forearm_r|r_forearm/i, /righthand|hand_r|r_hand/i, 'forward');
    tryChain('leg-l', 'الساق اليسرى', /leftupleg|upleg_l|l_upleg|leftthigh|thigh_l/i, /leftleg|leftshin|shin_l|calf_l|l_calf/i, /leftfoot|foot_l|l_foot/i, 'forward');
    tryChain('leg-r', 'الساق اليمنى', /rightupleg|upleg_r|r_upleg|rightthigh|thigh_r/i, /rightleg|rightshin|shin_r|calf_r|r_calf/i, /rightfoot|foot_r|r_foot/i, 'forward');
    // Generic / fox style
    if (!chains.some((c) => c.id === 'leg-l')) {
      tryChain('leg-l', 'الساق اليسرى', /leg.*left|left.*leg/i, /knee.*left|left.*knee|shin.*left/i, /foot.*left|left.*foot|paw.*left/i, 'forward');
      tryChain('leg-r', 'الساق اليمنى', /leg.*right|right.*leg/i, /knee.*right|right.*knee|shin.*right/i, /foot.*right|right.*foot|paw.*right/i, 'forward');
    }
    return chains;
  }

  /* ---------------- helpers ---------------- */

  toggleSkeleton(show) {
    for (const h of this.skeletonHelpers) {
      this.root.remove(h);
    }
    this.skeletonHelpers = [];
    if (show) {
      // one helper per skinned mesh group
      const seen = new Set();
      this.root.traverse((o) => {
        if (o.isSkinnedMesh && o.skeleton && !seen.has(o.skeleton)) {
          seen.add(o.skeleton);
          const helper = new THREE.SkeletonHelper(o);
          helper.material.linewidth = 2;
          helper.frustumCulled = false;
          this.root.add(helper);
          this.skeletonHelpers.push(helper);
        }
      });
      if (!this.skeletonHelpers.length && this.bones.length) {
        const helper = new THREE.SkeletonHelper(this.root);
        helper.frustumCulled = false;
        this.root.add(helper);
        this.skeletonHelpers.push(helper);
      }
    }
    return show;
  }

  toggleJointMarkers(show, size = 0.02) {
    this.removeJointMarkers();
    if (!show) return false;
    const geo = new THREE.SphereGeometry(size, 8, 8);
    const mat = new THREE.MeshBasicMaterial({ color: 0xf0b429, depthTest: false, transparent: true, opacity: 0.9 });
    for (const b of this.bones) {
      const m = new THREE.Mesh(geo, mat);
      m.name = '__joint_marker';
      m.frustumCulled = false;
      b.add(m);
    }
    this.jointMarkers = true;
    return true;
  }

  removeJointMarkers() {
    const doomed = [];
    this.root.traverse((o) => { if (o.name === '__joint_marker') doomed.push(o); });
    for (const o of doomed) o.parent && o.parent.remove(o);
    this.jointMarkers = null;
  }

  setMorph(name, value) {
    const targets = this.morphs.get(name);
    if (!targets) return;
    for (const t of targets) {
      t.mesh.morphTargetInfluences[t.index] = value;
    }
  }

  snapshotPose() {
    this.poseSnapshot = this.bones.map((b) => ({
      bone: b,
      pos: b.position.clone(),
      quat: b.quaternion.clone(),
      scale: b.scale.clone(),
    }));
  }

  restorePose() {
    if (!this.poseSnapshot) return;
    for (const s of this.poseSnapshot) {
      s.bone.position.copy(s.pos);
      s.bone.quaternion.copy(s.quat);
      s.bone.scale.copy(s.scale);
    }
    this.stopAll(0);
    this.mixer.stopAllAction();
    this.mixer.uncacheRoot(this.root);
    this.actions.clear();
  }

  dispose() {
    this.mixer.stopAllAction();
    this.mixer.uncacheRoot(this.root);
    this.root.traverse((o) => {
      if (o.geometry) o.geometry.dispose();
      const mats = Array.isArray(o.material) ? o.material : [o.material];
      for (const m of mats) {
        if (!m) continue;
        for (const k of Object.keys(m)) {
          const v = m[k];
          if (v && v.isTexture) v.dispose();
        }
        m.dispose();
      }
    });
  }
}
