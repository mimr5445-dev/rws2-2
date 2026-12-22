// Loads bundled and imported models. Everything is cached by id.
import * as THREE from 'three';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import { KTX2Loader } from 'three/examples/jsm/loaders/KTX2Loader.js';
import { DRACOLoader } from 'three/examples/jsm/loaders/DRACOLoader.js';
import { MeshoptDecoder } from 'three/examples/jsm/libs/meshopt_decoder.module.js';
import { FBXLoader } from 'three/examples/jsm/loaders/FBXLoader.js';
import { OBJLoader } from 'three/examples/jsm/loaders/OBJLoader.js';
import { STLLoader } from 'three/examples/jsm/loaders/STLLoader.js';
import { BVHLoader } from 'three/examples/jsm/loaders/BVHLoader.js';
import { clone as skeletonClone } from 'three/examples/jsm/utils/SkeletonUtils.js';
import { Rig, bakeClip, normaliseCharacter, classifyBone } from './rig.js';
import { CHARACTERS, CLIPS, PROPS, HDRIS } from './catalog.js';
import * as db from './db.js';

export const base = new URL('./', document.baseURI).href;
let loader = null, ktx = null;

export function initLoaders(renderer) {
  ktx = new KTX2Loader().setTranscoderPath(base + 'lib/').setWorkerLimit(2).detectSupport(renderer);
  loader = new GLTFLoader().setKTX2Loader(ktx).setMeshoptDecoder(MeshoptDecoder)
    .setDRACOLoader(new DRACOLoader().setDecoderPath(base + 'lib/').setWorkerLimit(2));
}

const cache = new Map();
const once = (key, fn) => {
  if (!cache.has(key)) cache.set(key, fn().catch((e) => { cache.delete(key); throw e; }));
  return cache.get(key);
};
export const loadGLB = (url) => once('glb:' + url, () => loader.loadAsync(base + url));

// ---------------------------------------------------------------- characters

function tuneCharacter(root) {
  root.traverse((o) => {
    if (!o.isMesh) return;
    o.castShadow = o.receiveShadow = true; o.frustumCulled = false;
    for (const m of Array.isArray(o.material) ? o.material : [o.material]) {
      if (m.map) m.map.anisotropy = 4;
      if (m.transparent || m.alphaTest > 0) { // hair cards: solid core in the depth buffer, soft edges on top
        m.transparent = true; m.depthWrite = true; m.alphaTest = 0.35; m.side = THREE.DoubleSide; o.renderOrder = 2; m.forceSinglePass = true;
      }
      m.envMapIntensity = 1;
    }
  });
}

/** id: bundled name, or 'u:<id>' for an imported one. Returns { scene, rig, morphs, clips, female, ... } (a template; clone it per actor) */
export function loadCharacter(id) {
  return once('char:' + id, async () => {
    if (!id.startsWith('u:')) {
      const g = await loadGLB(`chars/${id}.glb`);
      const holder = new THREE.Group(); holder.add(g.scene); tuneCharacter(holder);
      const rig = new Rig(holder, { bindPose: false });
      return { id, root: holder, rig, clips: [], female: /Female/.test(id), direct: true, report: { humanoid: true, missing: [], bones: rig.bones.length, joints: rig.jointIndex.size } };
    }
    const rec = await db.get('models', id.slice(2));
    if (!rec) throw new Error('النموذج المستورد غير موجود على هذا الجهاز');
    const c = await parseCharacter(id, rec.data.slice(0), rec.file || rec.name, rec.map); c.female = !!rec.female; return c;
  });
}

/** Parses a model file of any supported format into { scene, animations, vrm } */
export async function parseModel(buf, name) {
  const ext = name.split('.').pop().toLowerCase();
  if (ext === 'glb' || ext === 'gltf' || ext === 'vrm') {
    const g = await loader.parseAsync(buf, '');
    let vrm = null; const J = g.parser.json, X = J.extensions || {};
    const hb = X.VRMC_vrm?.humanoid?.humanBones || X.VRM?.humanoid?.humanBones;
    if (hb) {
      vrm = []; const list = Array.isArray(hb) ? hb.map((b) => [b.bone, b.node]) : Object.entries(hb).map(([k, v]) => [k, v.node]);
      for (const [k, n] of list) { const j = VRM_JOINT(k); if (j) vrm.push([j, await g.parser.getDependency('node', n)]); }
    }
    return { scene: g.scene, animations: g.animations, vrm };
  }
  if (ext === 'fbx') { const s = new FBXLoader().parse(buf, ''); return { scene: s, animations: s.animations || [] }; }
  if (ext === 'obj') return { scene: new OBJLoader().parse(new TextDecoder().decode(buf)), animations: [] };
  if (ext === 'stl') return { scene: new THREE.Mesh(new STLLoader().parse(buf), new THREE.MeshStandardMaterial({ color: 0xb8b2a8, roughness: 0.7 })), animations: [] };
  if (ext === 'bvh') { const r = new BVHLoader().parse(new TextDecoder().decode(buf)); const s = new THREE.Group(); s.add(r.skeleton.bones[0]); dropReference(r.clip); return { scene: s, animations: [r.clip], bvh: true }; }
  throw new Error('صيغة غير مدعومة: ' + ext);
}

const VRM_JOINT = (k) => {
  const m = /^(left|right)(.+)$/.exec(k);
  if (!m) return { hips: 'hips', spine: 'spine', chest: 'chest', upperChest: 'upperChest', neck: 'neck', head: 'head', jaw: 'jaw' }[k];
  const s = m[1][0], r = m[2];
  const t = { Shoulder: 'Shoulder', UpperArm: 'UpperArm', LowerArm: 'LowerArm', Hand: 'Hand', UpperLeg: 'Thigh', LowerLeg: 'Calf', Foot: 'Foot', Toes: 'Toe', Eye: 'Eye' }[r];
  if (t) return s + t;
  const f = /^(Thumb|Index|Middle|Ring|Little)(Metacarpal|Proximal|Intermediate|Distal)$/.exec(r); if (!f) return null;
  const seg = f[1] === 'Thumb' ? { Metacarpal: 1, Proximal: 2, Intermediate: 2, Distal: 3 }[f[2]] : { Proximal: 1, Intermediate: 2, Distal: 3 }[f[2]];
  return seg ? s + (f[1] === 'Little' ? 'Pinky' : f[1]) + seg : null;
};

/** Drops a cached imported model after its bone map was corrected. */
export function forget(id) { cache.delete('char:' + id); }

export async function parseCharacter(id, buf, name, map) {
  const m = await parseModel(buf, name); tuneCharacter(m.scene);
  if (map) for (const j in map) { const b = map[j] && m.scene.getObjectByName(map[j]); if (b) (m.vrm ||= []).push([j, b]); }
  const { root, rig, report } = normaliseCharacter(m.scene, m.vrm);
  const clips = m.animations.filter((a) => a.tracks.length).map((a, i) => { a.name = a.name || 'حركة ' + (i + 1); return a; });
  return { id, root, rig, report, clips, imported: true, name };
}

export function instantiate(tpl) {
  const root = skeletonClone(tpl.root); root.traverse((o) => { if (o.isMesh) { o.frustumCulled = false; } });
  const rig = tpl.rig; const byName = new Map(); let i = 0;
  // same traversal order as the template: match bones by position in the tree
  const a = [], b = []; tpl.root.traverse((o) => a.push(o)); root.traverse((o) => b.push(o)); a.forEach((o, k) => byName.set(o, b[k]));
  return { root, bones: rig.bones.map((o) => byName.get(o)) };
}

// ---------------------------------------------------------------- motions

const sets = {
  male: { url: 'anims/male.glb' }, female: { url: 'anims/female.glb' }, a1: { url: 'anims/action1.glb' }, a2: { url: 'anims/action2.glb' },
};
function loadSet(k) {
  return once('set:' + k, async () => {
    const g = await loadGLB(sets[k].url); const root = new THREE.Group(); root.add(g.scene);
    const rig = new Rig(root, { bindPose: false });
    return { rig, clips: new Map(g.animations.map((a) => [a.name, a])) };
  });
}

/** user motion library (imported clips): id -> { name } */
/** Mocap files often start with one frame of a T-pose before the real motion. */
function dropReference(clip) {
  const q = clip.tracks.filter((t) => t.ValueTypeName === 'quaternion' && t.times.length > 3); let a = 0, b = 0; const A = new THREE.Quaternion(), B = new THREE.Quaternion();
  for (const t of q) { a = Math.max(a, A.fromArray(t.values, 0).angleTo(B.fromArray(t.values, 4))); b = Math.max(b, A.fromArray(t.values, 4).angleTo(B.fromArray(t.values, 8))); } if (a < 0.6 || a < b * 4) return;
  const dt = q[0].times[1]; for (const t of clip.tracks) { const n = t.getValueSize(); t.times = t.times.slice(1).map((x) => x - dt); t.values = t.values.slice(n); } clip.resetDuration();
}

export async function loadUserClip(id) {
  return once('uclip:' + id, async () => {
    const rec = await db.get('motions', id); if (!rec) throw new Error('الحركة المستوردة غير موجودة');
    const m = await parseModel(rec.data.slice(0), rec.file); const root = new THREE.Group(); root.add(m.scene);
    const rig = new Rig(root, { bindPose: !m.bvh });
    return { rig, clip: m.animations[rec.index || 0], loop: rec.loop };
  });
}

const baked = new Map(); // rig signature + clip -> BakedClip
export const bakedKey = (tpl, name) => tpl.rig.signature + (tpl.female ? 'f' : 'm') + '/' + name;
export const getBaked = (tpl, name) => baked.get(bakedKey(tpl, name)) || null;

const inflight = new Map();
/** Makes sure `name` is ready for this character. */
export async function ensureClip(tpl, name) {
  const key = bakedKey(tpl, name); if (baked.has(key)) return baked.get(key);
  if (inflight.has(key)) return inflight.get(key);
  const p = (async () => {
    let clip, src, loop = false;
    if (name.startsWith('own:')) { clip = tpl.clips.find((c) => c.name === name.slice(4)); src = tpl.rig; loop = true; }
    else if (name.startsWith('u:')) { const u = await loadUserClip(name.slice(2)); clip = u.clip; src = u.rig; loop = u.loop; }
    else {
      const info = CLIPS[name]; if (!info) return null; loop = info.loop;
      const s = await loadSet(info.set || (tpl.female ? 'female' : 'male')); clip = s.clips.get(info.src || name); src = s.rig;
    }
    if (!clip) return null;
    const b = bakeClip(clip, src, tpl.rig); b.loop = loop; b.name = name;
    b.stride = Math.hypot(b.travel[0], b.travel[2]) || 1.2;
    baked.set(key, b); return b;
  })().finally(() => inflight.delete(key));
  inflight.set(key, p); return p;
}

// ---------------------------------------------------------------- props and light maps

export function loadProp(id) {
  return once('prop:' + id, async () => {
    let scene, size, clips = [];
    if (id.startsWith('u:')) {
      const rec = await db.get('models', id.slice(2)); if (!rec) throw new Error('المجسم المستورد غير موجود على هذا الجهاز');
      const m = await parseModel(rec.data.slice(0), rec.file || rec.name); scene = m.scene; clips = m.animations; size = 0;
    } else { const p = PROPS[id]; if (!p) throw new Error('مجسم غير معروف: ' + id); const g = await loadGLB(p.file || `props/${id}.glb`); scene = g.scene; size = p.size; clips = g.animations; if (p.turn) scene.rotation.y = p.turn; }
    const root = new THREE.Group(); root.add(scene); root.updateMatrixWorld(true);
    const box = new THREE.Box3().setFromObject(root, true); const d = box.getSize(new THREE.Vector3());
    let k = 1; const big = Math.max(d.x, d.y, d.z);
    if (size) k = size / big; else if (big > 60 || big < 0.02) k = 1.5 / big;
    scene.scale.multiplyScalar(k); const c = box.getCenter(new THREE.Vector3());
    scene.position.sub(new THREE.Vector3(c.x, box.min.y, c.z)).multiplyScalar(k);
    root.traverse((o) => { if (o.isMesh) { o.castShadow = o.receiveShadow = true; } });
    return { id, root, clips, size: d.multiplyScalar(k) };
  });
}

/** Environment light: JPEG base + log2 gain map -> linear half-float equirect. */
export function loadHDRI(name) {
  return once('hdri:' + name, async () => {
    const px = async (u) => {
      const b = await createImageBitmap(await (await fetch(base + u)).blob(), { colorSpaceConversion: 'none' });
      const c = document.createElement('canvas'); c.width = b.width; c.height = b.height; const x = c.getContext('2d', { willReadFrequently: true });
      x.drawImage(b, 0, 0); return x.getImageData(0, 0, b.width, b.height);
    };
    const [a, g] = await Promise.all([px(`hdri/${name}.jpg`), px(`hdri/${name}.g.png`)]);
    const W = a.width, H = a.height, out = new Uint16Array(W * H * 4), lin = new Float32Array(256), gain = new Float32Array(256);
    for (let i = 0; i < 256; i++) { const s = i / 255; lin[i] = s <= 0.04045 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4; gain[i] = 2 ** ((i / 255) * 16); }
    const half = THREE.DataUtils.toHalfFloat, one = half(1), sx = g.width / W, sy = g.height / H;
    for (let y = 0; y < H; y++) {
      const gy = (Math.min(g.height - 1, (y * sy) | 0)) * g.width, o = (H - 1 - y) * W;
      for (let x = 0; x < W; x++) {
        const s = (y * W + x) * 4, d = (o + x) * 4, k = gain[g.data[(gy + ((x * sx) | 0)) * 4]];
        out[d] = half(Math.min(65000, lin[a.data[s]] * k)); out[d + 1] = half(Math.min(65000, lin[a.data[s + 1]] * k)); out[d + 2] = half(Math.min(65000, lin[a.data[s + 2]] * k)); out[d + 3] = one;
      }
    }
    const t = new THREE.DataTexture(out, W, H, THREE.RGBAFormat, THREE.HalfFloatType);
    t.mapping = THREE.EquirectangularReflectionMapping; t.minFilter = t.magFilter = THREE.LinearFilter; t.wrapS = THREE.RepeatWrapping; t.colorSpace = THREE.LinearSRGBColorSpace; t.needsUpdate = true;
    return { tex: t, ...(HDRIS[name] || {}) };
  });
}

export const thumbOf = (id) => base + `chars/${id}.webp`;
export { CHARACTERS, classifyBone };
