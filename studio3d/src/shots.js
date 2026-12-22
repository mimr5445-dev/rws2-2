// Film camera. Every shot is a function of time, so preview and export match.
import * as THREE from 'three';
import { smooth } from './solve.js';
const V = (x = 0, y = 0, z = 0) => new THREE.Vector3(x, y, z), Y = V(0, 1, 0);
const n1 = (t, s) => Math.sin(t * 1.13 + s) * 0.5 + Math.sin(t * 2.37 + s * 2.1) * 0.27 + Math.sin(t * 5.3 + s * 3.7) * 0.1;
export const SENSOR = 24; // mm, sensor height of a 3:2 full frame; lens names match real cinema framing
export const fovOf = (mm, aspect) => (2 * Math.atan((SENSOR * Math.min(1, 1.5 / Math.max(aspect, 1))) / 2 / mm) * 180) / Math.PI;
export const LENSES = [18, 24, 35, 50, 85, 135];
export const FRAMINGS = [['wide', 'واسعة'], ['full', 'كاملة'], ['medium', 'متوسطة'], ['close', 'قريبة'], ['detail', 'قريبة جدا'], ['ots', 'من فوق الكتف'], ['low', 'من الأسفل'], ['high', 'من الأعلى'], ['side', 'جانبية'], ['back', 'من الخلف']];
export const MOVES = [['push', 'تقدم نحو الهدف'], ['pull', 'ابتعاد'], ['left', 'انزلاق يسار'], ['right', 'انزلاق يمين'], ['up', 'رافعة لأعلى'], ['down', 'رافعة لأسفل'], ['panl', 'التفات يسار'], ['panr', 'التفات يمين'], ['zoom', 'زوم سينمائي'], ['vertigo', 'تأثير الدوار']];

export const newShot = (t0, dur, key) => ({ id: 's' + Math.random().toString(36).slice(2, 8), t0, dur, mode: 'free', keys: [{ t: 0, ...key }], ease: 'smooth', shake: 0, dof: { on: false, f: 2, target: null, dist: 3 }, inn: 'cut', out: 'cut' });

/** Camera placement for a classic framing of `actor`, `other` for over-the-shoulder. */
export function framePose(kind, actor, other, aspect = 16 / 9, lens = 50) {
  const head = actor.joint('head').clone(), root = actor.root.position.clone(), yaw = actor.state.yaw; const h = Math.max(0.6, head.y - root.y + 0.16); const f = V(Math.sin(yaw), 0, Math.cos(yaw)), l = V(Math.cos(yaw), 0, -Math.sin(yaw));
  const tan = Math.tan((fovOf(lens, aspect) * Math.PI) / 360); const dist = (span) => span / 2 / tan / Math.min(1, aspect / 0.9); const eye = head.clone().setY(head.y + 0.06 * (h / 1.7)); let p, t;
  // Lying, falling or swimming bodies are framed by where the limbs really are.
  const J = ['head', 'chest', 'hips', 'lHand', 'rHand', 'lFoot', 'rFoot', 'lCalf', 'rCalf'].filter((j) => actor.J.has(j)).map((j) => actor.joint(j).clone()), box = new THREE.Box3().setFromPoints(J.length ? J : [head]), low = head.y - box.min.y < Math.max(box.max.x - box.min.x, box.max.z - box.min.z) * 0.9;
  const from = (span, ang, up, tgt) => { t = tgt; const d = dist(span), a = ang * (Math.PI / 180); p = t.clone().addScaledVector(f, Math.cos(a) * d).addScaledVector(l, Math.sin(a) * d); p.y += up; };
  if (low && !/^(close|detail|ots|side)$/.test(kind)) { const c = box.getCenter(V()), R = box.getSize(V()).length() + 0.35; from(R * (kind === 'wide' ? 2 : kind === 'medium' ? 0.85 : 1.15), kind === 'back' ? 160 : 55, 0, c); const d = p.distanceTo(t), e = { low: 0.06, high: 1.1, wide: 0.45 }[kind] ?? 0.55, k = V(p.x - t.x, 0, p.z - t.z).normalize(); p.copy(t).addScaledVector(k, Math.cos(e) * d); p.y = t.y + Math.sin(e) * d; }
  else if (kind === 'wide') from(h * 2.3, 28, 0.35, root.clone().setY(root.y + h * 0.62)); else if (kind === 'full') from(h * 1.28, 18, 0.1, root.clone().setY(root.y + h * 0.5)); else if (kind === 'medium') from(h * 0.62, 22, 0.05, eye.clone().setY(eye.y - h * 0.17)); else if (kind === 'close') from(h * 0.27, 24, 0.0, eye.clone().setY(eye.y - h * 0.03)); else if (kind === 'detail') from(h * 0.13, 14, 0, eye);
  else if (kind === 'low') { from(h * 1.1, 20, 0, root.clone().setY(root.y + h * 0.62)); p.y = root.y + 0.25; } else if (kind === 'high') { from(h * 1.7, 25, 0, root.clone().setY(root.y + h * 0.55)); p.y = root.y + h * 2.1; } else if (kind === 'side') from(h * 0.62, 90, 0, eye.clone().setY(eye.y - h * 0.16)); else if (kind === 'back') { from(h * 0.95, 168, 0.18, eye.clone().setY(eye.y - h * 0.2)); }
  else { // over the shoulder: stand behind `other`, look at `actor`
    const o = other || null; if (!o) return framePose('back', actor, null, aspect, lens); const oh = o.joint('head').clone(); const d = eye.clone().sub(oh).setY(0); const D = d.length() || 1; d.normalize(); const s = V(d.z, 0, -d.x); p = oh.clone().addScaledVector(d, -0.75).addScaledVector(s, 0.38); p.y = oh.y + 0.13; t = eye.clone().addScaledVector(d, 0).addScaledVector(s, 0.12 * Math.min(1, D / 2)); t.y -= 0.05;
  }
  if (actor.stage?.clearView) { const D = p.distanceTo(t); p = actor.stage.clearView(t, p); lens = Math.max(16, Math.round(lens * Math.min(1, p.distanceTo(t) / D))); } return { p: p.toArray(), tg: t.toArray(), lens };
}

/** Second key for a ready-made camera move, computed from the first. */
export function moveKey(kind, key, amount = 1) {
  const p = V(...key.p), t = V(...key.tg), d = t.clone().sub(p), D = d.length(); d.normalize(); const s = V().crossVectors(d, Y).normalize(), u = V(0, 1, 0); const k = { p: key.p.slice(), tg: key.tg.slice(), lens: key.lens }; const w = (P, T, lens) => ({ p: P.toArray(), tg: T.toArray(), lens: lens || k.lens });
  const m = D * 0.35 * amount; if (kind === 'push') return w(p.clone().addScaledVector(d, m), t); if (kind === 'pull') return w(p.clone().addScaledVector(d, -m * 1.4), t); if (kind === 'left' || kind === 'right') { const o = s.multiplyScalar((kind === 'left' ? -1 : 1) * m * 1.1); return w(p.clone().add(o), t.clone().add(o)); } if (kind === 'up' || kind === 'down') return w(p.clone().addScaledVector(u, (kind === 'up' ? 1 : -1) * Math.min(m * 1.4, kind === 'down' ? Math.max(0.1, p.y * 0.6) : 9)), t);
  if (kind === 'panl' || kind === 'panr') return w(p, p.clone().add(t.clone().sub(p).applyAxisAngle(Y, (kind === 'panl' ? 1 : -1) * 0.45 * amount))); if (kind === 'zoom') return w(p, t, Math.min(200, key.lens * (1 + 0.7 * amount))); if (kind === 'vertigo') { const np = p.clone().addScaledVector(d, m * 1.4), r = np.distanceTo(t) / D; return w(np, t, Math.max(12, key.lens * r)); } return k;
}

const cr = (a, b, c, d, t) => 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
/** Where the shot's camera is at scene time t: { p, t, lens, roll, focus } */
export function evalShot(s, time, api) {
  const x = Math.max(0, Math.min(s.dur, time - s.t0)); const out = { p: V(), t: V(), lens: 35, roll: s.roll || 0 };
  if (s.mode === 'orbit') { const c = (api.point(s.target) || V()).clone(); c.y += s.up || 0; const u = s.ease === 'linear' ? x / s.dur : smooth(x / s.dur); const a = ((s.from ?? 0) + (s.sweep ?? 90) * u) * (Math.PI / 180), r = s.r ?? 3; out.p.set(c.x + Math.sin(a) * r, c.y + (s.h ?? 0.4), c.z + Math.cos(a) * r); out.t.copy(c); out.lens = s.lens || 35; }
  else if (s.mode === 'follow') { // rides with a person or vehicle; averaging its path over time removes the jitter of steps
    let X = 0, Z = 0, S = 0, C = 0, Yy = 0, n = 0; const w = s.smooth ?? 0.8; for (let i = -4; i <= 4; i++) { const r = api.rootAt(s.target, time + (i / 4) * w * 0.5); if (!r) break; const k = 5 - Math.abs(i); X += r.x * k; Z += r.z * k; Yy += r.y * k; S += Math.sin(r.yaw) * k; C += Math.cos(r.yaw) * k; n += k; }
    const yaw = Math.atan2(S, C), o = V(...(s.off || [0.5, 1.6, -2.6])).applyAxisAngle(Y, s.lockYaw === false ? 0 : yaw), base = V(X / (n || 1), Yy / (n || 1), Z / (n || 1)); out.p.copy(base).add(o); out.t.copy(base); out.t.y += s.aim ?? 1.45; if (s.ahead !== 0) out.t.addScaledVector(V(Math.sin(yaw), 0, Math.cos(yaw)), s.ahead ?? 0.4); out.lens = s.lens || 35; }
  else {
    const K = s.keys.slice().sort((a, b) => a.t - b.t); if (K.length === 1 || x <= K[0].t) { out.p.fromArray(K[0].p); out.t.fromArray(K[0].tg); out.lens = K[0].lens; }
    else if (x >= K[K.length - 1].t) { const k = K[K.length - 1]; out.p.fromArray(k.p); out.t.fromArray(k.tg); out.lens = k.lens; }
    else { let i = 1; while (K[i].t < x) i++; const a = K[i - 1], b = K[i], z = K[i - 2] || a, w = K[i + 1] || b; let u = (x - a.t) / (b.t - a.t); const e = s.ease || 'smooth'; if (e === 'smooth') { if (K.length === 2) u = smooth(u); else if (i === 1) u = u * u * (2 - u); else if (i === K.length - 1) { const v = 1 - u; u = 1 - v * v * (2 - v); } } else if (e === 'in') u *= u; else if (e === 'out') u = 1 - (1 - u) ** 2; const c = (f) => V(...[0, 1, 2].map((n) => cr(z[f][n], a[f][n], b[f][n], w[f][n], u))); out.p.copy(c('p')); out.t.copy(c('tg')); out.lens = a.lens * (b.lens / a.lens) ** u; }
    if (s.track) { const q = api.point(s.track); if (q) out.t.lerp(q, s.trackW ?? 1); }
  }
  if (s.shake) { const k = s.shake, d = out.p.distanceTo(out.t); const r = V().crossVectors(out.t.clone().sub(out.p), Y).normalize(); out.p.addScaledVector(r, n1(time * 1.6, 1) * 0.02 * k).y += n1(time * 1.7, 5) * 0.018 * k; out.t.addScaledVector(r, n1(time * 1.3, 9) * 0.012 * k * d).y += n1(time * 1.45, 14) * 0.011 * k * d; out.roll += n1(time * 1.1, 20) * 0.6 * k; }
  if (s.quake) { const e = Math.exp(-x * 2.2) * s.quake; out.t.y += Math.sin(x * 47) * 0.12 * e; out.t.x += Math.sin(x * 61) * 0.1 * e; }
  const q = s.dof?.target && api.point(s.dof.target); const dir = out.t.clone().sub(out.p).normalize(); out.focus = q ? Math.max(0.2, q.clone().sub(out.p).dot(dir)) : s.dof?.auto === false ? s.dof.dist : out.p.distanceTo(out.t); return out;
}
export function applyCamera(cam, o, aspect) {
  cam.position.copy(o.p); cam.up.set(0, 1, 0); cam.lookAt(o.t); if (o.roll) cam.rotateZ((o.roll * Math.PI) / 180); cam.aspect = aspect; cam.fov = fovOf(o.lens, aspect); cam.updateProjectionMatrix(); cam.updateMatrixWorld(true);
}
