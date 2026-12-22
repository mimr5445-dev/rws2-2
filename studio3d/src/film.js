// The film engine: shows a scene at any time t, plays sound, exports video.
import { startPlace } from './device.js';
import * as THREE from 'three';
import { Stage, defaultLight, QUALITY } from './stage.js';
import { Actor } from './actor.js';
import { loadProp, getBaked, base } from './assets.js';
import { evalShot, applyCamera } from './shots.js';
import { solveActor, smooth } from './solve.js';
import * as db from './db.js';

export const ASPECTS = { '16:9': 16 / 9, '2.39:1': 2.39, '9:16': 9 / 16, '1:1': 1, '4:3': 4 / 3 };
export const SOUNDS = { score: 'موسيقى درامية', drums: 'طبول', crowd: 'همهمة ناس', night: 'ليل وحشرات', rain: 'مطر', wind: 'ريح' };
export const newScene = (name, place = startPlace()) => ({ id: db.uid(), name, dur: 10, place, light: defaultLight(), actors: [], props: [], lamps: [], shots: [], titles: [], sounds: [] });
export const newProject = (name) => ({ v: 1, id: db.uid(), name, aspect: '16:9', fps: 30, scenes: [newScene('المشهد 1')], updated: Date.now() });

let phys = null; const physics = () => (phys ||= import('./physics.js'));
const _v = new THREE.Vector3();

export class PropNode {
  static async create(d) { const t = await loadProp(d.model); return new PropNode(d, t); }
  constructor(d, t) { this.data = d; this.tpl = t; this.root = new THREE.Group(); this.root.userData.prop = d.id; this.body = t.root.clone(); this.root.add(this.body); if (t.clips.length) { this.mixer = new THREE.AnimationMixer(this.body); this.mixer.clipAction(t.clips[0]).play(); } this.solve(); }
  solve() { this.solved = this.data.moves?.length ? solveActor({ start: this.data, moves: this.data.moves, blocks: [] }, () => null) : null; }
  at(t) { const d = this.data; const r = this.solved ? this.solved.rootAt(t) : d; return { x: r.x, z: r.z, yaw: (r.yaw || 0) + (this.solved && this.solved.roots[0]?.t0 <= t ? d.face || 0 : 0) }; }
  update(t, ctx) {
    const d = this.data, r = this.at(t); this.root.visible = !(d.hideAt != null && t >= d.hideAt) && !(d.showAt != null && t < d.showAt); this.root.position.set(r.x, (d.ground === false ? ctx.floor : ctx.ground(r.x, r.z) ?? ctx.floor) + (d.y || 0), r.z); this.root.rotation.set(d.rx || 0, r.yaw, d.rz || 0, 'YXZ'); this.root.scale.setScalar(d.scale || 1);
    if (this.mixer) this.mixer.setTime(t); const a = d.attach && ctx.actor(d.attach.actor);
    if (a) { const i = a.J.get(d.attach.joint || 'rHand'); if (i !== undefined) { const b = a.bones[i], k = d.attach.joint?.includes('Hand') ? 1 : 0; const tip = a.J.get((d.attach.joint || 'rHand').replace('Hand', 'Middle1')); this.root.position.setFromMatrixPosition(b.matrixWorld); if (tip !== undefined && k) this.root.position.lerp(_v.setFromMatrixPosition(a.bones[tip].matrixWorld), 0.8); const q = b.getWorldQuaternion(new THREE.Quaternion()).multiply(a.rig.worldQ[i].clone().invert()); const o = d.attach.off || [0, 0, 0], e = d.attach.rot || [0, 0, 0]; this.root.position.add(_v.fromArray(o).applyQuaternion(q)); this.root.quaternion.copy(q).multiply(new THREE.Quaternion().setFromEuler(new THREE.Euler(...e))); } }
  }
  dispose() { this.root.removeFromParent(); }
}

export class Film {
  constructor(canvas) { this.stage = new Stage(canvas); this.actors = new Map(); this.props = new Map(); this.lamps = new Map(); this.scene = null; this.t = 0; this.camT = new THREE.Vector3(); this.camP = new THREE.Vector3(0, 1.6, 4); this.physCache = new Map(); this.buffers = new Map();
    const S = this.stage; this.ctx = { get floor() { return S.floor; }, get uneven() { return S.uneven; }, ground: S.ground, actor: (id) => this.actors.get(id), point: (t, self) => this.point(t, self) }; }

  /** 'cam' | 'a:<id>[:joint]' | 'p:<id>' | [x,y,z] */
  point(t, self) {
    if (!t) return null; if (Array.isArray(t)) return new THREE.Vector3(...t); if (t === 'cam') return this.camP.clone(); const [k, id, j] = t.split(':'); if (k === 'a') { const a = this.actors.get(id); return a && a !== self ? a.joint(j || 'head') : j && a ? a.joint(j) : null; } if (k === 'p') { const p = this.props.get(id); return p ? p.root.position.clone().setY(p.root.position.y + (p.tpl.size.y * (p.data.scale || 1)) / 2) : null; } return null;
  }
  rootAt(t, time) { const [k, id] = (typeof t === 'string' ? t : '').split(':'); if (k === 'a') { const a = this.actors.get(id); if (!a?.solved) return null; const r = a.solved.rootAt(time); return { x: r.x, z: r.z, yaw: r.yaw, y: a.groundAt(r.x, r.z, this.ctx) }; } if (k === 'p') { const p = this.props.get(id); if (!p) return null; const r = p.at(time); return { ...r, y: this.stage.ground(r.x, r.z) + (p.data.y || 0) }; } return null; }

  /** Makes the stage match the scene data; keeps everything that did not change. */
  async sync(scene, onStep) {
    const token = (this.token = {}); const live = () => this.token === token; const fresh = this.scene !== scene; this.scene = scene; const st = this.stage; this.lastError = null;
    if (st.place?.id !== scene.place) { onStep?.('تحميل المكان'); await st.loadPlace(scene.place, scene.light); if (!live()) return false; } else await st.applyLight(scene.light);
    const jobs = []; const sweep = (map, list, key) => { for (const [id, o] of map) if (!list.some((d) => d.id === id && d.model === o.data[key])) { o.dispose(); map.delete(id); } }; sweep(this.actors, scene.actors, 'model'); sweep(this.props, scene.props, 'model');
    let left = 0; const track = (p, name) => { left++; jobs.push(p.catch((e) => { this.lastError = `${name}: ${e.message}`; console.error(name, e); }).finally(() => { left--; if (live()) onStep?.(left ? `تجهيز المشهد، بقي ${left}` : null); })); };
    for (const d of scene.props) { const o = this.props.get(d.id); if (o) { o.data = d; o.solve(); } else track(PropNode.create(d).then((n) => { if (!live() || this.props.has(d.id)) return; this.props.set(d.id, n); st.world.add(n.root); }), d.name); }
    for (const d of scene.actors) { const a = this.actors.get(d.id); if (a) { a.data = d; track(a.prepare(), d.name); } else track(Actor.create(d, st).then((n) => { if (!live() || this.actors.has(d.id)) return n.dispose(); this.actors.set(d.id, n); st.world.add(n.root); }), d.name); }
    this.syncLamps(scene); await Promise.all(jobs); if (!live()) return false; await this.bakePhysics(scene, onStep); onStep?.(null); return live();
  }
  syncLamps(scene) { for (const [id, l] of this.lamps) if (!scene.lamps.some((d) => d.id === id)) { l.removeFromParent(); l.target?.removeFromParent(); l.dispose(); this.lamps.delete(id); }
    for (const d of scene.lamps) { let l = this.lamps.get(d.id); if (l && l.userData.type !== d.type) { l.removeFromParent(); l.dispose(); l = null; } if (!l) { l = d.type === 'spot' ? new THREE.SpotLight(0xffffff, 1, 30, 0.5, 0.5, 1.8) : new THREE.PointLight(0xffffff, 1, 20, 1.8); l.userData.type = d.type; l.castShadow = d.type === 'spot' && [...this.lamps.values()].filter((x) => x.castShadow).length < 2; if (l.castShadow) { l.shadow.mapSize.set(1024, 1024); l.shadow.bias = -0.0008; l.shadow.normalBias = 0.02; l.shadow.radius = 3; } this.stage.scene.add(l); if (l.target) this.stage.scene.add(l.target); this.lamps.set(d.id, l); } l.userData.d = d; } this.placeLamps(); }
  placeLamps() { for (const l of this.lamps.values()) { const d = l.userData.d; l.position.set(d.x, this.stage.floor + d.y, d.z); l.color.set(d.color); l.intensity = d.power * (d.type === 'spot' ? 4 : 1.4); if (l.target) { const p = d.aim && this.point(d.aim); if (p) l.target.position.copy(p); else l.target.position.set(d.tx ?? d.x, this.stage.floor + 1.2, d.tz ?? d.z + 2); l.angle = (d.angle || 30) * (Math.PI / 180); l.target.updateMatrixWorld(); } } }

  async bakePhysics(scene, onStep) {
    for (const a of this.actors.values()) for (const b of a.data.blocks.filter((x) => x.clip === '@phys').sort((x, y) => x.t0 - y.t0)) {
      const d = a.data, key = JSON.stringify([d.model, d.start, d.scale, d.y, d.idle, d.moves.filter((m) => m.t0 < b.t0), d.blocks.filter((q) => q.t0 <= b.t0), scene.place, scene.props.map((p) => [p.model, p.x, p.z, p.yaw, p.scale])]);
      let c = this.physCache.get(key); if (!c) { onStep?.('حساب الفيزياء'); const P = await physics(); if (this.scene !== scene) return; for (const p of this.props.values()) { p.update(b.t0, this.ctx); p.root.updateMatrixWorld(true); } a.phys.delete(b.id); a.solve(); c = await P.bakeRagdoll(a, b, this.stage, this.ctx, [...this.props.values()].filter((p) => !p.data.attach).map((p) => p.root)); this.physCache.set(key, c); if (this.physCache.size > 24) this.physCache.delete(this.physCache.keys().next().value); }
      a.phys.set(b.id, c); a.solve();
    }
  }

  shotAt(t) { const S = this.scene?.shots || []; let s = null; for (const x of S) if (x.t0 <= t + 1e-6 && t < x.t0 + x.dur && (!s || x.t0 >= s.t0)) s = x; return s; }

  /** Puts everything where it belongs at time t. */
  evaluate(t) {
    this.t = t; const st = this.stage, c = this.ctx; for (const p of this.props.values()) if (!p.data.attach) p.update(t, c); for (const a of this.actors.values()) { a.update(t, c); a.root.visible = !a.data.hidden; }
    const s = this.shotAt(t); this.cam = s ? evalShot(s, t, { point: (x) => this.point(x), rootAt: (x, y) => this.rootAt(x, y) }) : null; if (this.cam) this.camP.copy(this.cam.p); this.shot = s;
    // glances and hands may aim at someone who was placed after them
    for (const a of this.actors.values()) if ([...a.data.looks, ...a.data.reach].some((l) => t >= l.t0 && t <= l.t0 + l.dur)) a.update(t, c);
    for (const p of this.props.values()) if (p.data.attach) p.update(t, c); this.placeLamps();
  }

  fadeAt(t, s) { if (!s) return { fade: 1 }; const e = 0.6; let f = 1, w = false; if (s.inn !== 'cut' && t - s.t0 < e) { f = smooth((t - s.t0) / e); w = s.inn === 'white'; } const r = s.t0 + s.dur - t; if (s.out !== 'cut' && r < e) { f = Math.min(f, smooth(r / e)); w = s.out === 'white'; } return { fade: f, fadeWhite: w }; }

  /** Draws the film camera. `aspect` belongs to the target canvas. */
  renderFilm(t, { quality, blur = 0, fps = 30 } = {}) {
    const st = this.stage, A = st.W / st.H; const go = (x) => { this.evaluate(x); if (this.cam) { applyCamera(st.camera, this.cam, A); const d = Math.min(26, Math.max(6, this.cam.p.distanceTo(this.cam.t) * 1.6 + 3)); st.aimSun(this.cam.t.clone().lerp(this.cam.p, 0.12), st.place.kind === 'dome' ? Math.min(d, 14) : d); } };
    const s0 = this.shotAt(t); if (blur > 1) { for (let i = 0; i < blur; i++) { const x = t + ((i / blur) * 0.5) / fps; go(this.shotAt(x) === s0 ? x : t); st.draw({ quality }); st.post.accumulate(i, blur); } } else { go(t); st.draw({ quality }); }
    const s = s0, c = this.cam; st.finish({ quality, blurred: blur > 1, seed: (t * fps) % 97, lens: c?.lens, dof: s?.dof?.on && c ? { on: true, f: s.dof.f, dist: c.focus } : null, exposure: s?.exposure, ...this.fadeAt(t, s) });
  }

  titlesAt(t) {
    const out = []; for (const x of this.scene?.titles || []) if (t >= x.t0 && t < x.t0 + x.dur) out.push({ ...x, a: Math.min(1, smooth((t - x.t0) / 0.4), smooth((x.t0 + x.dur - t) / 0.4)) });
    for (const a of this.scene?.actors || []) for (const s of a.speech) if (s.sub !== false && s.text && t >= s.t0 && t < s.t0 + s.dur + 0.2) out.push({ kind: 'sub', text: s.text, a: 1 }); return out;
  }
  drawTitles(g, W, H, t) {
    for (const x of this.titlesAt(t)) { const k = Math.min(W, H * 1.4); g.save(); g.globalAlpha = x.a; g.textAlign = 'center'; g.direction = 'rtl'; g.fillStyle = x.color || '#fff'; const size = (x.kind === 'title' ? 0.075 : x.kind === 'credit' ? 0.042 : 0.036) * k * (x.size || 1); g.font = `${x.kind === 'title' ? 800 : 600} ${size}px system-ui, "Noto Sans Arabic", "Noto Naskh Arabic", sans-serif`; g.shadowColor = 'rgba(0,0,0,.75)'; g.shadowBlur = size * 0.22; g.shadowOffsetY = size * 0.05;
      const lines = []; for (const para of x.text.split('\n')) { let l = ''; for (const w of para.split(' ')) { if (l && g.measureText(l + ' ' + w).width > W * 0.84) { lines.push(l); l = w; } else l = l ? l + ' ' + w : w; } lines.push(l); }
      const lh = size * 1.45, y = x.kind === 'title' || x.kind === 'credit' ? H * (x.y ?? 0.5) - ((lines.length - 1) * lh) / 2 : H * 0.925 - (lines.length - 1) * lh; lines.forEach((l, i) => g.fillText(l, W / 2, y + i * lh)); g.restore(); }
  }

  // ---------------------------------------------------------------- sound
  async buffer(src, ac) { if (this.buffers.has(src)) return this.buffers.get(src); const p = (async () => { let d; if (src.startsWith('b:')) d = await (await fetch(new URL('../sound/' + src.slice(2) + '.wav', base))).arrayBuffer(); else { const r = await db.get('audio', src.slice(2)); if (!r) throw new Error('الصوت غير موجود'); d = r.data.slice(0); } return ac.decodeAudioData(d); })(); this.buffers.set(src, p); p.catch(() => this.buffers.delete(src)); return p; }
  /** Schedules a scene's sound on any audio context (live or offline). */
  async schedule(scene, ac, out, at, from = 0) {
    const N = []; const one = (buf, t0, dur, o = {}) => { const end = Math.min(t0 + dur, scene.dur); if (end <= from) return; const n = ac.createBufferSource(), g = ac.createGain(); n.buffer = buf; n.loop = !!o.loop; const s = Math.max(t0, from), T = at + s - from, E = at + end - from, v = o.vol ?? 1, fi = o.fin || 0.01, fo = o.fout || 0.03; g.gain.setValueAtTime(s > t0 ? v : 0, T); if (s <= t0) g.gain.linearRampToValueAtTime(v, T + fi); g.gain.setValueAtTime(v, Math.max(T + fi, E - fo)); g.gain.linearRampToValueAtTime(0, Math.max(T + fi + 0.001, E)); n.connect(g); let tail = g; if (o.pan) { const p = ac.createStereoPanner(); p.pan.value = o.pan; g.connect(p); tail = p; } tail.connect(out); const off = (o.offset || 0) + s - t0; n.start(T, o.loop ? off % buf.duration : off); n.stop(E + 0.02); N.push(n); };
    const jobs = []; for (const s of scene.sounds) jobs.push(this.buffer(s.src, ac).then((b) => one(b, s.t0, s.loop ? s.dur : Math.min(s.dur, b.duration - (s.offset || 0)), { vol: s.vol, loop: s.loop, fin: s.fin, fout: s.fout, offset: s.offset })).catch((e) => console.warn(e.message))); for (const a of scene.actors) for (const s of a.speech) if (s.audio) jobs.push(this.buffer('u:' + s.audio, ac).then((b) => one(b, s.t0, s.dur, { vol: s.vol ?? 1.1 })).catch((e) => console.warn(e.message))); await Promise.all(jobs); return N;
  }
  async startSound(from) { const ac = (this.ac ||= new AudioContext()); await ac.resume(); this.stopSound(); const my = (this.soundToken = {}); const g = ac.createGain(); g.connect(ac.destination); await Promise.all([...this.scene.sounds.map((s) => this.buffer(s.src, ac)), ...this.scene.actors.flatMap((a) => a.speech.filter((s) => s.audio).map((s) => this.buffer('u:' + s.audio, ac)))].map((p) => p.catch(() => {}))); if (this.soundToken !== my) return null; const at = ac.currentTime + 0.06; this.playing = { nodes: await this.schedule(this.scene, ac, g, at, from), g }; return () => ac.currentTime - at + from; }
  stopSound() { this.soundToken = null; if (!this.playing) return; for (const n of this.playing.nodes) try { n.stop(); } catch { /* already ended */ } this.playing.g.disconnect(); this.playing = null; }
}
export { getBaked, QUALITY };
