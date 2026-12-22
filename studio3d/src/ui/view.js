// The viewport: free camera, touch gestures, picking, and editing helpers.
import * as THREE from 'three';
import { TransformControls } from 'three/examples/jsm/controls/TransformControls.js';
import { applyCamera } from '../shots.js';
import { ASPECTS } from '../film.js';
import { Path } from '../solve.js';
const V = (...a) => new THREE.Vector3(...a);
const AMBER = 0xffb020, TEAL = 0x35c4b0;

const boneGeo = (() => { const g = new THREE.ConeGeometry(0.5, 0.82, 4, 1).translate(0, 0.59, 0).toNonIndexed(), b = new THREE.ConeGeometry(0.5, 0.18, 4, 1).rotateX(Math.PI).translate(0, 0.09, 0).toNonIndexed(); const p = new Float32Array([...g.attributes.position.array, ...b.attributes.position.array]), n = new THREE.BufferGeometry(); n.setAttribute('position', new THREE.BufferAttribute(p, 3)); n.computeVertexNormals(); return n; })();
const flat = (color, o = {}) => new THREE.MeshBasicMaterial({ color, depthTest: false, transparent: true, opacity: 0.95, toneMapped: false, fog: false, ...o });

/** Shows every bone of a character as a solid shape, over the skin. */
export class Skeleton {
  constructor(actor) { this.a = actor; const rig = actor.rig; this.links = []; rig.parent.forEach((p, i) => { if (p >= 0 && rig.worldP[i].distanceTo(rig.worldP[p]) > 0.006 && !(rig.jointOf[p] === null && rig.worldP[p].length() < 0.02)) this.links.push([p, i]); });
    this.m = new THREE.InstancedMesh(boneGeo, new THREE.MeshLambertMaterial({ depthTest: false, transparent: true, opacity: 0.88, emissive: 0x555555, fog: false }), this.links.length); this.m.frustumCulled = false; this.m.renderOrder = 900; const c = new THREE.Color(); this.links.forEach(([p], k) => { const j = rig.jointOf[p]; this.m.setColorAt(k, c.set(j ? (j[0] === 'l' && j !== 'l' && /^[lr][A-Z]/.test(j) ? 0x4fb3ff : /^r[A-Z]/.test(j) ? 0xff8a5c : 0xf2d06b) : 0x9aa0aa)); }); }
  update() { const a = V(), b = V(), d = V(), q = new THREE.Quaternion(), M = new THREE.Matrix4(), s = V(), up = V(0, 1, 0); this.links.forEach(([p, i], k) => { a.setFromMatrixPosition(this.a.bones[p].matrixWorld); b.setFromMatrixPosition(this.a.bones[i].matrixWorld); const L = d.subVectors(b, a).length() || 1e-4; q.setFromUnitVectors(up, d.divideScalar(L)); const w = Math.min(0.07, L * 0.24); this.m.setMatrixAt(k, M.compose(a, q, s.set(w, L, w))); }); this.m.instanceMatrix.needsUpdate = true; }
  dispose() { this.m.removeFromParent(); this.m.dispose(); }
}

export class View {
  constructor(app, box, canvas) {
    this.app = app; this.film = app.film; this.box = box; this.cv = canvas; this.titles = box.querySelector('.titles'); this.free = { t: V(0, 1, 0), r: 5, yaw: 0.5, pitch: 0.2 }; this.mode = 'free'; this.dirty = true; this.pt = new Map(); this.ray = new THREE.Raycaster(); this.cam = this.film.stage.camera;
    const O = this.film.stage.overlay; this.ring = new THREE.Mesh(new THREE.RingGeometry(0.42, 0.47, 48).rotateX(-Math.PI / 2), flat(AMBER, { depthTest: true })); this.arrow = new THREE.Mesh(new THREE.ConeGeometry(0.07, 0.16, 3).rotateX(Math.PI / 2).translate(0, 0, 0.58), flat(AMBER, { depthTest: true })); this.ring.add(this.arrow); O.add(this.ring);
    this.box3 = new THREE.LineSegments(new THREE.EdgesGeometry(new THREE.BoxGeometry(1, 1, 1)), new THREE.LineBasicMaterial({ color: AMBER, toneMapped: false, fog: false })); O.add(this.box3); this.path = new THREE.Group(); O.add(this.path); this.rigs = new THREE.Group(); O.add(this.rigs); this.dots = new THREE.Group(); O.add(this.dots); this.icons = new THREE.Group(); O.add(this.icons);
    const g = (this.giz = new TransformControls(this.cam, canvas)); g.setMode('rotate'); g.setSpace('local'); g.size = 0.8; this.gp = new THREE.Object3D(); O.add(this.gp); O.add(g.getHelper()); g.addEventListener('dragging-changed', (e) => { this.gdrag = e.value; if (e.value) this.gz?.start?.(); else this.gz?.end?.(); }); g.addEventListener('objectChange', () => { this.gz?.change?.(this.gp); this.dirty = true; }); g.enabled = false; g.getHelper().visible = false;
    canvas.addEventListener('pointerdown', (e) => this.down(e)); canvas.addEventListener('pointermove', (e) => this.move(e)); for (const n of ['pointerup', 'pointercancel']) canvas.addEventListener(n, (e) => this.up(e)); canvas.addEventListener('wheel', (e) => { e.preventDefault(); this.leaveCam(); this.free.r = Math.min(120, Math.max(0.25, this.free.r * Math.exp(e.deltaY * 0.001))); this.dirty = true; }, { passive: false }); canvas.addEventListener('contextmenu', (e) => e.preventDefault());
    new ResizeObserver(() => this.resize()).observe(box); this.loop = this.loop.bind(this); requestAnimationFrame(this.loop);
  }
  resize() { const W = this.box.clientWidth, H = this.box.clientHeight; if (!W || !H || this.app.exporting) return; let w = W, hh = H; if (this.mode === 'cam') { const a = ASPECTS[this.app.project?.aspect] || 16 / 9; if (W / H > a) w = H * a; else hh = W / a; } this.cv.style.width = w + 'px'; this.cv.style.height = hh + 'px'; Object.assign(this.titles.style, { width: w + 'px', height: hh + 'px' }); this.film.stage.resize(w, hh); this.titles.width = w * 2; this.titles.height = hh * 2; this.dirty = true; }
  setMode(m) { if (this.mode === m) return; if (m === 'free' && this.film.cam) this.fromCam(); this.mode = m; this.resize(); this.app.refreshBar?.(); }
  fromCam() { const c = this.film.cam; if (!c) return; const d = c.p.clone().sub(c.t); this.free.r = Math.max(0.3, d.length()); this.free.t.copy(c.t); this.free.yaw = Math.atan2(d.x, d.z); this.free.pitch = Math.asin(THREE.MathUtils.clamp(d.y / this.free.r, -1, 1)); this.freeLens = c.lens; }
  leaveCam() { if (this.mode === 'cam') this.setMode('free'); }
  focus(p, r) { this.leaveCam(); this.free.t.copy(p); if (r) this.free.r = r; this.dirty = true; }
  freeCam() { const f = this.free, c = Math.cos(f.pitch); return { p: V(f.t.x + Math.sin(f.yaw) * c * f.r, f.t.y + Math.sin(f.pitch) * f.r, f.t.z + Math.cos(f.yaw) * c * f.r), t: f.t.clone(), lens: this.freeLens || 32, roll: 0 }; }
  /** The free view as a camera key */
  key() { const c = this.freeCam(); return { p: c.p.toArray().map((v) => +v.toFixed(3)), tg: c.t.toArray().map((v) => +v.toFixed(3)), lens: Math.round(c.lens) }; }

  // ---------------------------------------------------------------- frame
  loop(now) { requestAnimationFrame(this.loop); if (this.app.exporting || !this.film.scene || document.hidden) return; this.app.tick?.(now); if (!this.dirty && !this.app.playing && !this.live) return; this.dirty = false; this.draw(); this.pace(now); }
  /** Drops the preview quality once when the phone cannot keep up. Export quality is not affected. */
  pace(now) { const d = now - (this.lastAt || 0); this.lastAt = now; if (!this.app.playing && !this.live) return void (this.slow = 0); if (d > 400) return; this.slow = (this.slow || 0) * 0.96 + (d > 55 ? 1 : 0) * 0.04; const st = this.film.stage; if (this.slow > 0.7 && st.quality !== 'low') { this.slow = 0; st.setQuality('low'); this.resize(); } }
  draw() {
    const F = this.film, st = F.stage, t = this.app.time; const useCam = this.mode === 'cam' && F.shotAt(t); if (!st.place) return;
    if (useCam) { st.overlay.visible = false; this.helpers(false); F.renderFilm(t, { fps: this.app.project?.fps || 30 }); this.helpers(true); this.drawTitles(t); return; }
    if (this.live) this.live(); else F.evaluate(t); st.overlay.visible = !this.app.playing || !!this.live || !!this.showBones; const c = this.freeCam(); const g = st.ground(c.p.x, c.p.z); if (g != null && c.p.y < g + 0.08) c.p.y = g + 0.08; applyCamera(this.cam, c, st.W / st.H); st.aimSun(c.t.clone(), Math.min(26, Math.max(4, this.free.r * 1.3 + 2))); this.over(); st.draw(); st.finish({ lens: c.lens, grade: { ...st.grade, vig: 0.05, grain: 0 }, grain: false }); this.drawTitles(null);
  }
  helpers(v) { this.film.stage.set.traverse((o) => { if (o.name === 'helper') o.visible = v; }); }
  drawTitles(t) { const g = this.titles.getContext('2d'); g.clearRect(0, 0, this.titles.width, this.titles.height); if (t != null) this.film.drawTitles(g, this.titles.width, this.titles.height, t); }

  over() {
    const { app, film: F } = this, S = app.selObj?.(); this.ring.visible = this.box3.visible = false; this.arrow.visible = false; const px = this.free.r / 6;
    if (S?.type === 'actor') { const a = F.actors.get(S.d.id); if (a) { this.ring.visible = this.arrow.visible = !this.posing; this.ring.position.copy(a.root.position).y += 0.02; this.ring.rotation.y = a.root.rotation.y; this.ring.scale.setScalar(a.data.scale || 1); } }
    if (S?.type === 'prop') { const p = F.props.get(S.d.id); if (p) { this.box3.visible = true; const k = p.data.scale || 1; this.box3.scale.copy(p.tpl.size).multiplyScalar(k * 1.02); this.box3.quaternion.copy(p.root.quaternion); this.box3.position.copy(p.root.position).add(V(0, (p.tpl.size.y * k) / 2, 0).applyQuaternion(p.root.quaternion)); } }
    if (this.skel) this.skel.update(); if (this.posing) this.updateDots(px); for (const m of this.icons.children) m.quaternion.copy(this.cam.quaternion), m.scale.setScalar(Math.max(0.12, this.cam.position.distanceTo(m.position) * 0.035)); for (const m of this.path.children) if (m.userData.i != null) m.scale.setScalar(Math.max(0.6, this.cam.position.distanceTo(m.position) * 0.14));
  }
  /** Lamps, shot cameras and the selected path */
  refresh() {
    const { app } = this; const clear = (g) => { for (const o of [...g.children]) { o.removeFromParent(); o.geometry?.dispose(); o.material?.dispose(); } }; clear(this.icons); clear(this.path); this.dirty = true; if (!app.scene || app.screen === 'lab') return; const fl = this.film.stage.floor;
    for (const l of app.scene.lamps) { const m = new THREE.Mesh(new THREE.CircleGeometry(0.5, 20), flat(l.color)); m.position.set(l.x, fl + l.y, l.z); m.userData = { sel: ['lamp', l.id] }; m.renderOrder = 910; const r = new THREE.Mesh(new THREE.RingGeometry(0.6, 0.72, 24), flat(app.sel?.id === l.id ? AMBER : 0xffffff)); m.add(r); this.icons.add(m); }
    const S = app.selObj?.(); const mv = S && (S.type === 'actor' || S.type === 'prop') ? S.d.moves : null; if (!mv) return; let from = [S.d.start?.x ?? S.d.x, S.d.start?.z ?? S.d.z];
    for (const m of mv.slice().sort((a, b) => a.t0 - b.t0)) { const pts = [from, ...m.pts], P = new Path(pts), on = app.selItem?.id === m.id || app.drawing === m; const L = []; const n = Math.max(2, Math.ceil(P.length / 0.25)); for (let i = 0; i <= n; i++) { const q = P.at((i / n) * P.length); L.push(V(q[0], this.film.stage.ground(q[0], q[1]) + 0.05, q[1])); } if (L.length > 1 && P.length > 0.05) { const T = new THREE.Mesh(new THREE.TubeGeometry(new THREE.CatmullRomCurve3(L), L.length * 2, on ? 0.022 : 0.012, 5), flat(on ? AMBER : TEAL, { opacity: on ? 0.95 : 0.55 })); T.renderOrder = 880; this.path.add(T); }
      m.pts.forEach((p, i) => { const d = new THREE.Mesh(new THREE.SphereGeometry(0.07, 14, 10), flat(on ? AMBER : TEAL)); d.position.set(p[0], this.film.stage.ground(p[0], p[1]) + 0.06, p[1]); d.renderOrder = 890; d.userData = { i, m }; this.path.add(d); }); from = m.pts[m.pts.length - 1]; }
  }

  // ---------------------------------------------------------------- joints
  startPose(actor, joints, onPick) { this.endPose(); this.posing = { actor, onPick }; for (const j of joints) { const i = actor.J.get(j); if (i === undefined) continue; const ik = /Hand$|Foot$/.test(j), small = /\d$|Eye|Toe/.test(j); const m = new THREE.Mesh(new THREE.SphereGeometry(small ? 0.35 : 1, 12, 8), flat(ik ? TEAL : 0xffffff)); m.userData = { j, i, small }; m.renderOrder = 920; this.dots.add(m); } this.dirty = true; }
  endPose() { if (this.posing) this.posing.actor.live = null; this.posing = null; this.gz = null; this.giz.detach(); this.giz.enabled = false; this.giz.getHelper().visible = false; for (const o of [...this.dots.children]) { o.removeFromParent(); o.geometry.dispose(); o.material.dispose(); } this.dirty = true; }
  updateDots() { const { actor } = this.posing; for (const d of this.dots.children) { d.position.setFromMatrixPosition(actor.bones[d.userData.i].matrixWorld); d.scale.setScalar(Math.min(0.03, this.cam.position.distanceTo(d.position) * 0.0085)); d.material.color.set(d.userData.j === this.posing.cur ? AMBER : /Hand$|Foot$/.test(d.userData.j) ? TEAL : 0xffffff); } if (!this.gdrag && this.posing.cur && this.giz.object) { const b = actor.bones[actor.J.get(this.posing.cur)]; this.gp.position.setFromMatrixPosition(b.matrixWorld); b.getWorldQuaternion(this.gp.quaternion); this.gp.updateMatrixWorld(true); } this.giz.getHelper().updateMatrixWorld(true); }
  gizmo(j, handlers) { this.posing.cur = j; if (!j) { this.gz = null; this.giz.detach(); this.giz.enabled = false; this.giz.getHelper().visible = false; } else { this.gz = handlers; this.updateDots(); const b = this.posing.actor.bones[this.posing.actor.J.get(j)]; this.gp.position.setFromMatrixPosition(b.matrixWorld); b.getWorldQuaternion(this.gp.quaternion); this.gp.updateMatrixWorld(true); this.giz.attach(this.gp); this.giz.enabled = true; this.giz.getHelper().visible = true; } this.dirty = true; }

  // ---------------------------------------------------------------- input
  at(e) { const r = this.cv.getBoundingClientRect(); return [((e.clientX - r.left) / r.width) * 2 - 1, 1 - ((e.clientY - r.top) / r.height) * 2, r]; }
  rayOf(e) { const [x, y] = this.at(e); this.ray.setFromCamera(new THREE.Vector2(x, y), this.cam); return this.ray.ray; }
  /** First point of the ground under the finger */
  groundAt(e) { const r = this.rayOf(e), g = this.film.stage.ground, p = V(); let a = 0; for (let t = 0.2; t < 200; t += Math.max(0.1, t * 0.02)) { r.at(t, p); const y = g(p.x, p.z); if (p.y <= y) { let lo = a, hi = t; for (let i = 0; i < 14; i++) { const m = (lo + hi) / 2; r.at(m, p); if (p.y <= g(p.x, p.z)) hi = m; else lo = m; } r.at(hi, p); return p; } a = t; } return null; }
  onPlane(e, y) { const r = this.rayOf(e); return r.intersectPlane(new THREE.Plane(V(0, 1, 0), -y), V()); }
  screen(p) { const r = this.cv.getBoundingClientRect(), q = p.clone().project(this.cam); return q.z > 1 ? null : [(q.x * 0.5 + 0.5) * r.width + r.left, (0.5 - q.y * 0.5) * r.height + r.top]; }
  near(e, p, d) { const s = this.screen(p); return s ? Math.hypot(s[0] - e.clientX, s[1] - e.clientY) < d : false; }
  pick(e) {
    let best = null, bd = 1e9; const F = this.film, r = this.rayOf(e).clone(); for (const m of this.icons.children) if (this.near(e, m.position, 24)) return m.userData.sel;
    for (const a of F.actors.values()) { if (!a.root.visible) continue; const pts = ['head', 'chest', 'hips', 'lCalf', 'rCalf', 'lFoot', 'rFoot'].map((j) => a.joint(j)); const s = pts.map((p) => this.screen(p)); if (!s[0]) continue; const H = Math.abs(s[0][1] - (s[5]?.[1] ?? s[0][1])) || 60, w = Math.max(18, H * 0.13); const d = Math.min(...[[0, 1], [1, 2], [2, 3], [2, 4], [3, 5], [4, 6]].map(([i, k]) => seg(e.clientX, e.clientY, s[i], s[k]))); if (d < w) { const z = pts[1].distanceTo(this.cam.position); if (z < bd) { bd = z; best = ['actor', a.data.id]; } } }
    for (const p of F.props.values()) { const inv = p.root.matrixWorld.clone().invert(), q = r.clone().applyMatrix4(inv), s = p.tpl.size, hit = q.intersectBox(new THREE.Box3(V(-s.x / 2, 0, -s.z / 2), V(s.x / 2, s.y, s.z / 2)), V()); if (hit) { const z = hit.applyMatrix4(p.root.matrixWorld).distanceTo(this.cam.position); if (z < bd && z > 0.3) { bd = z; best = ['prop', p.data.id]; } } } return best;
  }
  down(e) {
    this.cv.setPointerCapture(e.pointerId); this.pt.set(e.pointerId, [e.clientX, e.clientY]); if (this.gdrag || (this.giz.enabled && this.giz.axis)) { this.g = null; return; } const g = (this.g = { x: e.clientX, y: e.clientY, t: performance.now(), n: this.pt.size, moved: false }); const A = this.app; if (this.pt.size > 1) { this.drag?.cancel?.(); this.drag = null; g.moved = true; return; }
    if (A.playing || this.mode === 'cam') return; if (this.grab) { this.drag = this.grab(e); if (this.drag) return; }
    if (this.posing) { let b = null, bd = 26; for (const d of this.dots.children) { const s = this.screen(d.position); if (!s) continue; const D = Math.hypot(s[0] - e.clientX, s[1] - e.clientY) + (d.userData.small ? 6 : 0); if (D < bd) { bd = D; b = d; } } if (b) { this.drag = this.posing.onPick(b.userData.j, e) || { move() {}, end() {} }; } return; }
    for (const d of this.path.children) if (d.userData.i != null && this.near(e, d.position, 24)) { this.drag = A.dragPoint(d.userData.m, d.userData.i); return; }
    if (A.drawing) return; const hit = this.pick(e); if (hit && A.sel?.id === hit[1] && hit[0] !== 'cam') this.drag = A.dragObj(hit, e);
  }
  move(e) {
    const p = this.pt.get(e.pointerId); if (!p) return; const dx = e.clientX - p[0], dy = e.clientY - p[1]; if (this.gdrag || !this.g) { p[0] = e.clientX; p[1] = e.clientY; return; } const g = this.g; if (!g.moved && Math.hypot(e.clientX - g.x, e.clientY - g.y) < 7) return; if (!g.moved && this.drag) this.drag.start?.(); g.moved = true; const f = this.free;
    if (this.drag) { p[0] = e.clientX; p[1] = e.clientY; this.drag.move(e); this.dirty = true; return; } this.leaveCam();
    if (this.pt.size === 1) { if (e.buttons & 2 || e.shiftKey) this.pan(dx, dy); else { f.yaw -= dx * 0.0065; f.pitch = THREE.MathUtils.clamp(f.pitch + dy * 0.0055, -1.2, 1.5); } p[0] = e.clientX; p[1] = e.clientY; }
    else { const o = [...this.pt.entries()].find(([k]) => k !== e.pointerId)[1]; const d0 = Math.hypot(p[0] - o[0], p[1] - o[1]), d1 = Math.hypot(e.clientX - o[0], e.clientY - o[1]); f.r = THREE.MathUtils.clamp((f.r * d0) / Math.max(20, d1), 0.25, 120); this.pan(dx / 2, dy / 2); p[0] = e.clientX; p[1] = e.clientY; } this.dirty = true;
  }
  pan(dx, dy) { const f = this.free, H = this.cv.clientHeight, k = (2 * f.r * Math.tan((this.cam.fov * Math.PI) / 360)) / H; const r = V(Math.cos(f.yaw), 0, -Math.sin(f.yaw)), u = V(-Math.sin(f.pitch) * Math.sin(f.yaw), Math.cos(f.pitch), -Math.sin(f.pitch) * Math.cos(f.yaw)); f.t.addScaledVector(r, -dx * k).addScaledVector(u, dy * k); }
  up(e) { this.pt.delete(e.pointerId); const g = this.g, d = this.drag; if (this.pt.size) return; this.g = null; this.drag = null; if (!g) return; if (d) { if (g.moved) d.end?.(); else d.tap?.(e); this.dirty = true; return; } if (g.moved || performance.now() - g.t > 600 || g.n > 1) return; if (this.posing) return; this.app.tapView(e); }
}
function seg(x, y, a, b) { if (!a || !b) return 1e9; const dx = b[0] - a[0], dy = b[1] - a[1], l = dx * dx + dy * dy, t = l ? Math.max(0, Math.min(1, ((x - a[0]) * dx + (y - a[1]) * dy) / l)) : 0; return Math.hypot(x - a[0] - dx * t, y - a[1] - dy * t); }
