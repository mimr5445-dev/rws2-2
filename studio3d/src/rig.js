// Smart rig layer: recognises any humanoid skeleton, normalises it, and
// retargets motion between skeletons with different proportions / rest poses.
import * as THREE from 'three';

const V = () => new THREE.Vector3();
const Q = () => new THREE.Quaternion();

export const FINGERS = ['Thumb', 'Index', 'Middle', 'Ring', 'Pinky'];
export const SIDES = ['l', 'r'];
/** joint -> joint whose position gives the limb direction in the rest pose */
const NEXT = {};
for (const s of SIDES) {
  Object.assign(NEXT, {
    [s + 'Shoulder']: s + 'UpperArm', [s + 'UpperArm']: s + 'LowerArm', [s + 'LowerArm']: s + 'Hand',
    [s + 'Hand']: s + 'Middle1', [s + 'Thigh']: s + 'Calf', [s + 'Calf']: s + 'Foot',
  });
  for (const f of FINGERS) for (const n of [1, 2]) NEXT[s + f + n] = s + f + (n + 1);
}

export const ARABIC_JOINT = {
  hips: 'الحوض', spine: 'أسفل الظهر', chest: 'الصدر', upperChest: 'أعلى الصدر', neck: 'الرقبة', head: 'الرأس', jaw: 'الفك',
  Shoulder: 'الكتف', UpperArm: 'العضد', LowerArm: 'الساعد', Hand: 'اليد', Thigh: 'الفخذ', Calf: 'الساق', Foot: 'القدم', Toe: 'أصابع القدم',
  Thumb: 'الإبهام', Index: 'السبابة', Middle: 'الوسطى', Ring: 'البنصر', Pinky: 'الخنصر', Eye: 'العين',
};
export function jointLabel(j) {
  if (ARABIC_JOINT[j]) return ARABIC_JOINT[j];
  const side = j[0] === 'l' ? 'الأيسر' : 'الأيمن';
  const m = /^[lr]([A-Z][A-Za-z]+?)(\d?)$/.exec(j);
  if (!m) return j;
  const fem = /Hand|Calf|Foot|Index|Middle|Eye|Toe/.test(m[1]);
  return `${ARABIC_JOINT[m[1]] || m[1]} ${fem ? side.replace('الأيسر', 'اليسرى').replace('الأيمن', 'اليمنى') : side}${m[2] ? ' ' + m[2] : ''}`;
}

/** Human ranges (degrees) used by the lab limits, the pose tool and the ragdoll. */
export const JOINT_LIMIT = {
  spine: 25, chest: 22, upperChest: 18, neck: 40, head: 45, Shoulder: 25, UpperArm: 100, LowerArm: 145, Hand: 70,
  Thigh: 110, Calf: 145, Foot: 45, Toe: 45,
};
export const limitFor = (j) => JOINT_LIMIT[j] ?? JOINT_LIMIT[j.slice(1).replace(/\d$/, '')] ?? 90;

/** Classifies one bone name. Returns a canonical joint name, 'spine*' for any spine link, or null. */
export function classifyBone(raw) {
  let n = raw.replace(/^.*[:|]/, '');
  const biped = /^Bip\d+[ _]/.test(n);
  n = n.replace(/^(mixamorig\d*|Bip\d+|J_(Bip|Sec|Adj)|DEF|ORG|CC_Base|b|bn|jnt|bone|Character1|Avatar|rig|def|sk|SK)[ _.-]+/i, '').replace(/^C[ _.-]+/, '').replace(/^mixamorig\d*/i, '');
  let side = '';
  const take = (re, s) => { if (!side && re.test(n)) { side = s; n = n.replace(re, (m, a, b) => (typeof a === 'string' ? a : '') + '_' ); } };
  take(/^(left)(?=[A-Z_ .-]|$)/i, 'l'); take(/^(right)(?=[A-Z_ .-]|$)/i, 'r');
  if (side) n = n.replace(/^(left|right)/i, '');
  take(/(?:^|[ _.-])(?:L|l|Left|left|LEFT)(?=[ _.-]|\d|$)/, 'l');
  take(/(?:^|[ _.-])(?:R|r|Right|right|RIGHT)(?=[ _.-]|\d|$)/, 'r');
  if (!side) { const m = /^([lr])(?=[A-Z])|^([LR])(?=[A-Z][a-z])/.exec(n); if (m) { side = (m[1] || m[2]).toLowerCase(); n = n.slice(1); } }
  if (!side) { const m = /(Left|Right)$/.exec(n); if (m) { side = m[1] === 'Left' ? 'l' : 'r'; n = n.slice(0, -m[1].length); } }
  if (!side) { const m = /[a-z\d]([LR])$/.exec(n); if (m) { side = m[1].toLowerCase(); n = n.slice(0, -1); } }
  const digits = (/(\d+)\D*$/.exec(n) || [])[1];
  const k = n.toLowerCase().replace(/[^a-z]/g, '');
  if (/end$|nub|leaf|twist|ik|pole|ctrl|helper|roll|target|socket|weapon|attach|metacarpal|corrective/.test(k) && !/^(toebase)$/.test(k)) return null;
  if (side) {
    if (biped && k === 'finger' && digits) {
      const f = +digits[0], seg = digits.length > 1 ? +digits[1] + 1 : 1;
      return FINGERS[f] && seg <= 3 ? side + FINGERS[f] + seg : null;
    }
    for (const f of FINGERS) {
      if (k.includes(f.toLowerCase()) || (f === 'Pinky' && /little|pinkie/.test(k)) || (f === 'Middle' && /handmid|^mid/.test(k))) {
        if (/toe|foot/.test(k)) return null;
        let seg = digits ? +digits[digits.length - 1] : /proximal/.test(k) ? 1 : /intermediate/.test(k) ? 2 : /distal/.test(k) ? 3 : 1;
        if (/proximal/.test(k)) seg = 1; else if (/intermediate/.test(k)) seg = 2; else if (/distal/.test(k)) seg = 3;
        return seg >= 1 && seg <= 3 ? side + f + seg : null;
      }
    }
    if (/^(clavicle|collar|collarbone|shoulder)$/.test(k)) return side + 'Shoulder';
    if (/forearm|lowerarm|lowarm|elbow|armlower/.test(k)) return side + 'LowerArm';
    if (/^(upperarm|uparm|arm|shldr|shldrbend|armupper|upperarmbend)$/.test(k)) return side + 'UpperArm';
    if (/^(hand|wrist|palm)$/.test(k)) return side + 'Hand';
    if (/^(thigh|upleg|upperleg|thighbend|legupper|hip|femur)$/.test(k)) return side + 'Thigh';
    if (/^(calf|leg|shin|lowerleg|lowleg|knee|leglower|tibia)$/.test(k)) return side + 'Calf';
    if (/^(foot|ankle)$/.test(k)) return side + 'Foot';
    if (/^(toe|toebase|ball|toes)$/.test(k)) return side + 'Toe';
    if (/^(eye|eyeball|faceeye)$/.test(k)) return side + 'Eye';
    return null;
  }
  if (/^(hips?|pelvis)$/.test(k)) return 'hips';
  if (/^(spine|chest|upperchest|abdomen|abdomenlower|abdomenupper|chestlower|chestupper|torso|waist|lowerback|spinea|spineb|spinec)$/.test(k)) return 'spine*';
  if (/^(neck|necklower|neckupper)$/.test(k)) return 'neck';
  if (/^head$/.test(k)) return 'head';
  if (/^(jaw|mjaw|jawroot)$/.test(k)) return 'jaw';
  return null;
}

/** Finds the humanoid joints in a list of bones (Object3D). Returns Map(joint -> bone) */
export function mapSkeleton(bones, vrm) {
  const map = new Map();
  if (vrm) for (const [j, b] of vrm) map.set(j, b);
  const depth = (b) => { let d = 0; for (let p = b.parent; p; p = p.parent) d++; return d; };
  const list = bones.map((b) => [b, classifyBone(b.userData?.name || b.name), depth(b)]).sort((a, b) => a[2] - b[2]);
  for (const [b, j] of list) if (j && j !== 'spine*' && !map.has(j)) map.set(j, b);
  // BVH style: LeftShoulder(=upperArm) with no separate clavicle, Hips named "root"
  for (const s of SIDES) {
    if (map.has(s + 'Shoulder') && !map.has(s + 'UpperArm')) { map.set(s + 'UpperArm', map.get(s + 'Shoulder')); map.delete(s + 'Shoulder'); }
  }
  if (!map.has('hips') && map.has('lThigh') && map.has('rThigh')) {
    const up = new Set(); for (let p = map.get('lThigh').parent; p; p = p.parent) up.add(p);
    for (let p = map.get('rThigh').parent; p; p = p.parent) if (up.has(p)) { map.set('hips', p); break; }
  }
  // Spine: whatever links hips to neck/head, in order.
  const top = map.get('neck') || map.get('head');
  const hips = map.get('hips');
  if (top && hips) {
    const chain = [];
    for (let p = top.parent; p && p !== hips; p = p.parent) chain.unshift(p);
    if (chain[0]?.parent === hips) {
      const names = chain.length === 1 ? ['spine'] : chain.length === 2 ? ['spine', 'chest'] : ['spine', 'chest', 'upperChest'];
      if (chain.length > 3) { map.set('spine', chain[0]); map.set('chest', chain[Math.floor(chain.length / 2)]); map.set('upperChest', chain[chain.length - 1]); }
      else names.forEach((n, i) => map.set(n, chain[i]));
    }
  }
  return map;
}

const ESSENTIAL = ['hips', 'spine', 'head', 'lUpperArm', 'lLowerArm', 'lHand', 'rUpperArm', 'rLowerArm', 'rHand', 'lThigh', 'lCalf', 'lFoot', 'rThigh', 'rCalf', 'rFoot'];

/**
 * A rig: flat, parent-first list of bones with rest transforms expressed in
 * the model's own frame (+Y up, +Z forward, +X = character's left).
 */
export class Rig {
  /** @param root Object3D holding the skeleton. It must have no parent transform that matters. */
  constructor(root, { bones, vrm, bindPose = true } = {}) {
    this.root = root;
    const list = [];
    const skel = new Set();
    root.traverse((o) => { if (o.isSkinnedMesh) for (const b of o.skeleton.bones) skel.add(b); });
    if (bindPose) root.traverse((o) => { if (o.isSkinnedMesh) o.skeleton.pose(); });
    const all = bones || (skel.size ? null : []);
    // include every node between the root and the skeleton so rest FK is exact
    const need = new Set(all || skel);
    if (!need.size) root.traverse((o) => { if (o !== root && !o.isMesh && !o.isLight && !o.isCamera) need.add(o); });
    for (const b of [...need]) for (let p = b.parent; p && p !== root; p = p.parent) need.add(p);
    root.traverse((o) => { if (o !== root && need.has(o)) list.push(o); });
    this.bones = list;
    this.index = new Map(list.map((b, i) => [b, i]));
    this.parent = list.map((b) => this.index.get(b.parent) ?? -1);
    this.names = list.map((b) => b.name);
    this.joints = mapSkeleton(list.filter((b) => !b.isMesh), vrm);
    this.jointIndex = new Map([...this.joints].map(([j, b]) => [j, this.index.get(b)]).filter(([, i]) => i !== undefined));
    this.jointOf = list.map(() => null);
    for (const [j, i] of this.jointIndex) this.jointOf[i] = j;
    this.missing = ESSENTIAL.filter((j) => !this.jointIndex.has(j));
    this.humanoid = this.missing.length <= 2 && this.jointIndex.has('hips') && this.jointIndex.has('head');
    this.captureRest();
  }

  captureRest() {
    this.restQ = this.bones.map((b) => b.quaternion.clone().normalize());
    this.restP = this.bones.map((b) => b.position.clone());
    this.root.updateMatrixWorld(true);
    const inv = this.root.matrixWorld.clone().invert(); const m = new THREE.Matrix4(); const s = V();
    this.worldQ = []; this.worldP = []; this.worldS = [];
    this.bones.forEach((b, i) => {
      m.multiplyMatrices(inv, b.matrixWorld); const p = V(), q = Q(); m.decompose(p, q, s);
      this.worldP[i] = p; this.worldQ[i] = q; this.worldS[i] = s.x;
    });
    const P = (j) => (this.jointIndex.has(j) ? this.worldP[this.jointIndex.get(j)] : null);
    this.P = P;
    const lt = P('lThigh'), rt = P('rThigh'), hd = P('head'), hp = P('hips');
    if (lt && rt && hd && hp) {
      const up = hd.clone().sub(lt.clone().add(rt).multiplyScalar(0.5)).normalize();
      const left = lt.clone().sub(rt); left.addScaledVector(up, -left.dot(up)).normalize();
      this.frame = Q().setFromRotationMatrix(new THREE.Matrix4().makeBasis(left, up, V().crossVectors(left, up)));
      const lf = P('lFoot'), rf = P('rFoot');
      const foot = lf && rf ? (up.dot(lf) + up.dot(rf)) / 2 : 0;
      this.hipHeight = up.dot(hp) - foot;
      this.legLength = lt && P('lCalf') && lf ? lt.distanceTo(P('lCalf')) + P('lCalf').distanceTo(lf) : this.hipHeight;
      this.height = up.dot(hd) - foot;
    } else { this.frame = Q(); this.hipHeight = 1; this.legLength = 0.9; this.height = 1.6; }
    this.dir = {};
    for (const j in NEXT) { const a = P(j), b = P(NEXT[j]); if (a && b) this.dir[j] = b.clone().sub(a).normalize(); }
    for (const s of SIDES) if (!this.dir[s + 'Hand'] && this.dir[s + 'LowerArm']) this.dir[s + 'Hand'] = null;
    this.signature = this.names.join('|').length + ':' + this.names.length + ':' + this.names[0] + ':' + this.restQ.slice(0, 12).map((q) => (q.x * 50 | 0) + ',' + (q.y * 50 | 0)).join(';') + ':' + this.hipHeight.toFixed(3);
  }

  /** World (model space) rest rotation re-expressed so the character faces +Z, Y up. */
  canonQ(i) { return this.frame.clone().invert().multiply(this.worldQ[i]); }
}

const boneKey = (n) => n.replace(/[ _.:]/g, '').toLowerCase();

/** Samples an AnimationClip track set by node name. */
function tracksByBone(clip, rig) {
  const byKey = new Map(rig.bones.map((b, i) => [boneKey(b.userData?.name || b.name), i]));
  for (const [i, b] of rig.bones.entries()) { byKey.set(boneKey(b.name), i); byKey.set(boneKey(b.uuid), i); }
  const out = [];
  for (const t of clip.tracks) {
    const dot = t.name.lastIndexOf('.'); const prop = t.name.slice(dot + 1);
    let node = t.name.slice(0, dot); const m = /bones\[(.+)\]/.exec(node); if (m) node = m[1]; node = node.replace(/^.*[/|]/, '');
    if (prop !== 'quaternion' && prop !== 'position') continue;
    const i = byKey.get(boneKey(node)); if (i === undefined) continue;
    out.push({ i, prop, s: t.createInterpolant(new Float32Array(prop === 'position' ? 3 : 4)) });
  }
  return out;
}

/** A motion baked onto one skeleton: local rotations per bone + hip travel. Random access at any time. */
export class BakedClip {
  constructor(name, rig, n, fps, duration) {
    this.name = name; this.n = n; this.fps = fps; this.duration = duration;
    this.count = rig.bones.length;
    this.q = new Float32Array(n * this.count * 4);
    this.hip = new Float32Array(n * 3); // model space, relative to the rest hip position
    this.used = new Uint8Array(this.count);
    this.root = new Float32Array(n * 3); // x, z, yaw taken out of the hips (see rootize)
    this.travel = [0, 0, 0]; this.yaw = 0; this.hasRoot = false;
  }
  /** Root at clip time t: [x, z, yaw] relative to the first frame. */
  rootAt(t, out = [0, 0, 0]) {
    if (!this.hasRoot) { out[0] = out[1] = out[2] = 0; return out; }
    const f = Math.max(0, Math.min(this.n - 1, t * this.fps)); const a = Math.floor(f), b = Math.min(this.n - 1, a + 1), k = f - a;
    for (let c = 0; c < 3; c++) out[c] = this.root[a * 3 + c] * (1 - k) + this.root[b * 3 + c] * k;
    return out;
  }
  /** Writes local quaternions into `out` (Float32Array count*4) and hip offset into `hip`. */
  sample(t, out, hip) {
    const f = Math.max(0, Math.min(this.n - 1, t * this.fps)); const a = Math.floor(f), b = Math.min(this.n - 1, a + 1), k = f - a;
    const N = this.count * 4, A = a * N, B = b * N, q = this.q;
    for (let i = 0; i < N; i += 4) {
      const x0 = q[A + i], y0 = q[A + i + 1], z0 = q[A + i + 2], w0 = q[A + i + 3];
      let x1 = q[B + i], y1 = q[B + i + 1], z1 = q[B + i + 2], w1 = q[B + i + 3];
      const s = x0 * x1 + y0 * y1 + z0 * z1 + w0 * w1 < 0 ? -k : k, r = 1 - k;
      x1 = x0 * r + x1 * s; y1 = y0 * r + y1 * s; z1 = z0 * r + z1 * s; w1 = w0 * r + w1 * s;
      const l = 1 / (Math.sqrt(x1 * x1 + y1 * y1 + z1 * z1 + w1 * w1) || 1);
      out[i] = x1 * l; out[i + 1] = y1 * l; out[i + 2] = z1 * l; out[i + 3] = w1 * l;
    }
    for (let c = 0; c < 3; c++) hip[c] = this.hip[a * 3 + c] * (1 - k) + this.hip[b * 3 + c] * k;
  }
}

/** Bakes `clip` (made for `src`) onto `dst`. */
export function bakeClip(clip, src, dst, { trackRoot = true } = {}) {
  const dur = Math.max(clip.duration, 1 / 30);
  const fps = dur > 20 ? 15 : 30;
  const n = Math.max(2, Math.round(dur * fps) + 1);
  const out = new BakedClip(clip.name, dst, n, (n - 1) / dur, dur);
  const T = tracksByBone(clip, src);
  const nb = src.bones.length;
  const lq = src.restQ.map((q) => q.clone()), lp = src.restP.map((p) => p.clone());
  const wq = lq.map(() => Q()), wp = lq.map(() => V());
  const animated = new Set(T.map((t) => t.i));
  // direct copy when both skeletons share names and rest orientation
  const key = new Map(src.bones.map((b, i) => [boneKey(b.name), i]));
  const direct = dst.bones.map((b) => key.get(boneKey(b.name)) ?? -1);
  let same = 0, tot = 0;
  for (const [j, i] of dst.jointIndex) { if (/Eye|jaw/.test(j)) continue; tot++; const s = direct[i]; if (s >= 0 && src.jointOf[s] === j && src.restQ[s].angleTo(dst.restQ[i]) < 0.45) same++; }
  const isDirect = tot > 0 && same / tot > 0.9;
  const srcF = src.frame.clone().invert(), dstF = dst.frame.clone(), dstFi = dst.frame.clone().invert();
  const hs = src.jointIndex.get('hips'), hd = dst.jointIndex.get('hips');
  const scale = dst.hipHeight / (src.hipHeight || 1);
  // chain correspondences for retargeting
  const plan = [];
  if (!isDirect) {
    for (let i = 0; i < dst.bones.length; i++) {
      const j = dst.jointOf[i]; let s = j ? src.jointIndex.get(j) : undefined;
      if (s === undefined && j === 'upperChest') s = src.jointIndex.get('chest') ?? src.jointIndex.get('spine');
      if (s === undefined && j === 'chest') s = src.jointIndex.get('spine');
      if (s === undefined || j === 'jaw') { plan.push(null); continue; }
      const sj = src.jointOf[s];
      const align = Q();
      const a = dst.dir[j], b = src.dir[sj];
      if (a && b && !/Shoulder/.test(j)) align.setFromUnitVectors(a.clone().applyQuaternion(dstFi), b.clone().applyQuaternion(srcF));
      // W_dst = F_dst * D_canon * align * F_dst^-1 * restW_dst
      plan.push({ s, rest: src.canonQ(s).invert(), post: align.multiply(dst.canonQ(i)) });
    }
  }
  const dq = dst.bones.map(() => Q()); const tq = Q(), tq2 = Q(), hv = V();
  const hipRest = src.worldP[hs] ? src.worldP[hs].clone().applyQuaternion(srcF) : V();
  // BVH skeletons rest with the hips at the origin and the feet below it; put them back on the ground
  if (hs !== undefined && Math.abs(hipRest.y) < src.hipHeight * 0.3) { const k = T.find((t) => t.i === hs && t.prop === 'position'); hipRest.y = k ? src.hipHeight : hipRest.y; if (k) { const p = V().fromArray(k.s.evaluate(0)).applyQuaternion(srcF); hipRest.x = p.x; hipRest.z = p.z; } }
  const dstTop = Q(); // rotation above dst root bones is included in worldQ through parents
  for (let f = 0; f < n; f++) {
    const t = (f / (n - 1)) * dur;
    for (const k of T) { const r = k.s.evaluate(t); if (k.prop === 'quaternion') lq[k.i].fromArray(r).normalize(); else lp[k.i].fromArray(r); }
    // FK on the source
    for (let i = 0; i < nb; i++) {
      const p = src.parent[i];
      if (p < 0) { wq[i].copy(lq[i]); wp[i].copy(lp[i]); }
      else { wq[i].multiplyQuaternions(wq[p], lq[i]); wp[i].copy(lp[i]).multiplyScalar(src.worldS[p]).applyQuaternion(wq[p]).add(wp[p]); }
    }
    const row = f * dst.bones.length * 4;
    if (isDirect) {
      for (let i = 0; i < dst.bones.length; i++) {
        const s = direct[i]; const q = s >= 0 && animated.has(s) ? lq[s] : dst.restQ[i]; q.toArray(out.q, row + i * 4);
        if (s >= 0 && animated.has(s)) out.used[i] = 1;
      }
    } else {
      for (let i = 0; i < dst.bones.length; i++) {
        const p = dst.parent[i], pl = plan[i];
        const pw = p < 0 ? dstTop : dq[p];
        if (pl) {
          tq.multiplyQuaternions(srcF, wq[pl.s]).multiply(pl.rest).multiply(pl.post); // canonical world rotation
          dq[i].multiplyQuaternions(dstF, tq);
          tq2.copy(pw).invert().multiply(dq[i]).normalize(); out.used[i] = 1;
        } else { tq2.copy(dst.restQ[i]); dq[i].multiplyQuaternions(pw, tq2); }
        tq2.toArray(out.q, row + i * 4);
      }
    }
    if (hs !== undefined && hd !== undefined && trackRoot) {
      hv.copy(wp[hs]).applyQuaternion(srcF).sub(hipRest).multiplyScalar(scale);
      hv.toArray(out.hip, f * 3);
    }
  }
  out.isDirect = isDirect;
  if (hd !== undefined && trackRoot) rootize(out, dst);
  return out;
}

/** Moves horizontal travel (and heading, for turns) from the hips to the clip's root track. */
export function rootize(out, dst, force = false) {
  const hd = dst.jointIndex.get('hips'), n = out.n, N = out.count * 4;
  const Fi = dst.frame.clone().invert(), pw = dst.parent[hd] < 0 ? Q() : dst.worldQ[dst.parent[hd]].clone();
  const toCanon = Fi.clone().multiply(pw), toLocal = toCanon.clone().invert();
  const q0i = Q().fromArray(out.q, hd * 4).premultiply(toCanon).invert();
  const q = Q(), d = Q(), v = V(), up = new THREE.Vector3(0, 1, 0); const yaws = new Float32Array(n); let last = 0;
  for (let f = 0; f < n; f++) {
    d.fromArray(out.q, f * N + hd * 4).premultiply(toCanon).multiply(q0i);
    let y = 2 * Math.atan2(d.y, d.w); // twist about the vertical axis
    while (y - last > Math.PI) y -= 2 * Math.PI; while (y - last < -Math.PI) y += 2 * Math.PI;
    yaws[f] = last = y;
  }
  const L = (n - 1) * 3, x0 = out.hip[0], z0 = out.hip[2];
  const far = Math.hypot(out.hip[L] - x0, out.hip[L + 2] - z0);
  const turn = !force && Math.abs(yaws[n - 1]) > 0.5;
  if (far < 0.08 && !turn && !force) return out;
  out.hasRoot = true;
  for (let f = 0; f < n; f++) {
    out.root[f * 3] = out.hip[f * 3] - x0; out.root[f * 3 + 1] = out.hip[f * 3 + 2] - z0;
    out.hip[f * 3] = x0; out.hip[f * 3 + 2] = z0;
    if (turn) {
      out.root[f * 3 + 2] = yaws[f];
      const p = f * N + hd * 4; q.fromArray(out.q, p).premultiply(toCanon).premultiply(d.setFromAxisAngle(up, -yaws[f])).premultiply(toLocal).normalize().toArray(out.q, p);
      // the rest offset of the hips turns with the root
      v.set(x0, 0, z0);
    }
  }
  out.travel = [out.root[L], 0, out.root[L + 1]]; out.yaw = out.root[L + 2];
  return out;
}

/** Turns, scales and grounds an imported character so it stands at the origin facing +Z at human size. */
export function normaliseCharacter(scene, vrm) {
  const holder = new THREE.Group(); holder.name = 'char'; holder.add(scene);
  let rig = new Rig(holder, { vrm });
  const report = { bones: rig.bones.length, joints: rig.jointIndex.size, missing: rig.missing, humanoid: rig.humanoid, scaled: 1 };
  if (rig.humanoid) {
    const fix = rig.frame.clone().invert();
    if (Math.abs(fix.w) < 0.9995) { scene.quaternion.premultiply(fix); scene.position.applyQuaternion(fix); report.turned = true; }
    const h = rig.height; // ankle -> head joint, about 1.5 m on an adult
    if (h < 0.55 || h > 2.6) { const k = 1.52 / h; scene.scale.multiplyScalar(k); scene.position.multiplyScalar(k); report.scaled = k; }
    holder.updateMatrixWorld(true);
    const b = new THREE.Box3(); scene.traverse((o) => { if (o.isSkinnedMesh) { o.computeBoundingBox(); b.union(o.boundingBox.clone().applyMatrix4(o.matrixWorld)); } else if (o.isMesh) b.expandByObject(o); });
    if (!b.isEmpty()) {
      const c = b.getCenter(V()); const hp = scene.getObjectById(rig.joints.get('hips').id)?.getWorldPosition(V()) || c;
      scene.position.x -= hp.x; scene.position.z -= hp.z; scene.position.y -= b.min.y;
    }
    holder.updateMatrixWorld(true);
    rig = new Rig(holder, { vrm, bindPose: false });
  }
  return { root: holder, rig, report };
}
