import { PROPS } from '../catalog.js';
import * as THREE from 'three';
import { Film, newProject, newScene, ASPECTS, SOUNDS } from '../film.js';
import { View } from './view.js';
import { Timeline } from './timeline.js';
import { panels, loadLibrary } from './panels.js';
import { Lab } from './lab.js';
import { exportDialog } from './exportui.js';
import { demoProject } from '../demo.js';
import * as db from '../db.js';
import { h, put, ic, btn, ibtn, toast, ask, confirmBox, dialog, native, plural, fmtT, select } from './util.js';
import { thumbOf } from '../assets.js';
import { CREDITS } from '../credits.js';
import { checkLastRun, loading, weak, HEAVY } from '../device.js';

const $ = (q) => document.querySelector(q);
const clone = (o) => JSON.parse(JSON.stringify(o));
const SECTIONS = [['cast', 'users', 'الممثلون'], ['place', 'map', 'المكان'], ['camera', 'video', 'الكاميرا'], ['props', 'box', 'العناصر'], ['sound', 'music', 'الصوت'], ['titles', 'type', 'النصوص']];

class App {
  constructor() {
    this.time = 0; this.sel = null; this.selItem = null; this.section = 'cast'; this.undoS = []; this.redoS = []; this.screen = 'home'; this.film = new Film($('#cv')); this.view = new View(this, $('.vp'), $('#cv')); this.timeline = new Timeline(this, $('.tl')); this.lab = new Lab(this);
    checkLastRun(); this.film.stage.setQuality(localStorage.q || (weak() || Math.min(screen.width, screen.height) < 380 ? 'low' : 'mid')); this.buildChrome(); window.__back = () => this.back(); this.film.stage.renderer.domElement.addEventListener('webglcontextlost', () => { this.saveNow().finally(() => location.reload()); }); window.addEventListener('beforeunload', () => this.saveNow()); document.addEventListener('visibilitychange', () => { if (document.hidden) { this.pause(); this.saveNow(); } });
    window.addEventListener('keydown', (e) => { if (/INPUT|TEXTAREA|SELECT/.test(e.target.tagName) || this.screen !== 'edit') return; if (e.code === 'Space') { e.preventDefault(); this.toggle(); } else if ((e.ctrlKey || e.metaKey) && e.code === 'KeyZ') { e.preventDefault(); e.shiftKey ? this.redo() : this.undo(); } else if (e.code === 'Delete' || e.code === 'Backspace') this.removeSelected(); else if (e.code === 'ArrowLeft' || e.code === 'ArrowRight') this.seek(this.time + (e.code === 'ArrowRight' ? 1 : -1) / this.project.fps); });
    loadLibrary().then(() => this.home());
  }
  get scene() { return this.project?.scenes[this.si] || null; }
  setScreen(s) { this.screen = s; document.body.dataset.screen = s; requestAnimationFrame(() => this.view.resize()); }

  // ---------------------------------------------------------------- home
  async home() {
    this.pause(); await this.saveNow(); this.lab.leave(); this.view.endPose(); this.setScreen('home'); const list = (await db.all('projects').catch(() => [])).sort((a, b) => b.updated - a.updated); const el = $('.home');
    put(el, h('header.hh', native() && ibtn('خروج', 'arrow-right', () => native().exit()), h('h1', 'استوديو الأفلام'), ibtn('المصادر والتراخيص', 'info', () => this.credits())),
      h('div.hero', h('button.start', { onclick: () => this.create() }, ic('clapperboard'), h('b', 'فيلم جديد'), h('span', 'اختر مكانا وابدأ التصوير')), h('button.start.alt', { onclick: () => this.openLab() }, ic('bone'), h('b', 'مختبر الشخصيات'), h('span', 'حركات وعظام وفيزياء واستيراد'))),
      h('h2', 'أفلامك'), list.length ? h('div.films', list.map((p) => h('article.film', h('button.open', { onclick: () => this.open(p), 'aria-label': 'فتح ' + p.name }, p.thumb ? h('img', { src: p.thumb, alt: '' }) : h('span.nothumb', ic('film')), h('b', p.name), h('small', plural(p.scenes.length, 'مشهد واحد', 'مشهدان', 'مشاهد', 'مشهدا') + '، ' + fmtT(p.scenes.reduce((s, x) => s + x.dur, 0)))), ibtn('خيارات ' + p.name, 'ellipsis', () => this.filmMenu(p))))) : h('div.empty', h('p', 'لا توجد أفلام بعد. افتح الفيلم الجاهز لترى كيف يُبنى المشهد، ثم عدّل عليه كما تشاء.'), btn('افتح فيلما جاهزا', 'play', () => this.openDemo(), 'main')), list.length ? btn('فيلم جاهز للتجربة', 'play', () => this.openDemo(), 'quiet') : null);
  }
  filmMenu(p) { const d = dialog(p.name, h('div.menu', btn('إعادة التسمية', 'pencil', async () => { d.close(); const n = await ask('اسم الفيلم', p.name); if (n) { p.name = n; await db.put('projects', p); this.home(); } }), btn('نسخة مكررة', 'copy', async () => { d.close(); await db.put('projects', { ...clone(p), id: db.uid(), name: p.name + ' (نسخة)', updated: Date.now() }); this.home(); }), btn('حذف', 'trash-2', async () => { d.close(); if (await confirmBox('حذف الفيلم؟', `سيُحذف «${p.name}» نهائيا من هذا الجهاز.`, 'حذف')) { await db.del('projects', p.id); this.home(); } }, 'danger')), [['إغلاق', null]]); }
  credits() { dialog('المصادر والتراخيص', h('div.credits', CREDITS.map(([n, w, l, u]) => h('p', h('b', n), h('span', w), h('small', l), h('small', { dir: 'ltr' }, u)))), [['إغلاق', null]]); }
  /** Asks before loading a place that a phone with little memory may not hold. */
  async heavyOk(place) { return !weak() || !HEAVY.has(place) || confirmBox('مكان ثقيل', 'المدينة كبيرة، وقد يتوقف الاستوديو على هذا الجهاز أثناء تحميلها. فيلمك يبقى محفوظا.', 'افتحها'); }
  async openDemo() { const p = demoProject(); if (await this.heavyOk(p.scenes[0].place)) this.open(p); }
  async create() { const n = await ask('اسم الفيلم', 'فيلمي', 'ابدأ'); if (n == null) return; this.open(newProject(n)); this.section = 'place'; this.refresh(); }

  // ---------------------------------------------------------------- editor
  async open(p) { this.project = p; for (const s of p.scenes) s.lamps ||= []; this.si = 0; this.undoS = []; this.redoS = []; this.sel = this.selItem = null; this.time = 0; this.setScreen('edit'); this.view.mode = 'free'; await this.enterScene(0); if (this.scene.shots.length) { this.view.setMode('cam'); this.refreshBar(); } }
  async enterScene(i) { this.pause(); this.si = i; this.time = 0; this.sel = this.selItem = null; this.drawing = null; this.view.endPose(); this.refresh(); await this.sync(); this.homeView(); }
  homeView() { const a = this.scene.actors[0], st = this.film.stage, P = st.place; if (!P) return; const s = a ? [a.start.x, a.start.z, a.start.yaw] : P.spawn; const y = st.ground(s[0], s[1]) ?? st.floor; const f = this.view.free; f.t.set(s[0], y + 1.1, s[1]); f.r = P.indoor ? 3 : 5.5; f.yaw = (s[2] || 0) + 0.45; f.pitch = 0.14; if (P.indoor) { const c = this.view.freeCam(); f.r = Math.max(1.4, st.clearView(f.t, c.p).distanceTo(f.t)); } this.view.freeLens = P.indoor ? 24 : 32; this.view.dirty = true; }
  /** Brings the 3D world in line with the data; runs one at a time and never drops the last change. */
  sync() { this.wantSync = true; if (this.syncing) return this.syncing; loading(true); this.syncing = (async () => { while (this.wantSync) { this.wantSync = false; const s = this.scene; try { await this.film.sync(s, (m) => this.busy(m)); } catch (e) { console.error(e); this.film.lastError = e.message; } this.busy(null); if (this.screen === 'edit' && this.sel?.type === 'actor' && !this.selItem && !this.view.posing) this.refreshPanel(); if (this.film.lastError) toast('تعذر تحميل عنصر: ' + this.film.lastError, true); this.view.refresh(); } })().finally(() => { this.syncing = null; setTimeout(() => this.syncing || loading(false), 3000); this.saveSoon(); }); return this.syncing; }
  busy(m) { const b = $('.busy'); b.hidden = !m; b.lastElementChild.textContent = m || ''; }

  /** One undoable change. */
  edit(fn, { quiet } = {}) { this.mark(); fn(this.scene); this.changed(quiet); }
  mark() { this.undoS.push(JSON.stringify(this.project.scenes)); if (this.undoS.length > 80) this.undoS.shift(); this.redoS = []; }
  changed(quiet) { this.project.updated = Date.now(); if (!quiet) this.refresh(); this.sync(); this.view.dirty = true; }
  undo() { this.hop(this.undoS, this.redoS); } redo() { this.hop(this.redoS, this.undoS); }
  hop(a, b) { if (!a.length) return; b.push(JSON.stringify(this.project.scenes)); this.project.scenes = JSON.parse(a.pop()); this.si = Math.min(this.si, this.project.scenes.length - 1); if (this.selItem && !this.findItem()) this.selItem = null; if (this.sel && !this.selObj()) this.sel = null; this.view.endPose(); this.drawing = null; this.changed(); }
  saveSoon() { clearTimeout(this.saveT); this.saveT = setTimeout(() => this.saveNow(true), 900); }
  async saveNow(thumb) { clearTimeout(this.saveT); if (!this.project || this.screen === 'home') return; try { if (thumb && !this.playing && this.screen === 'edit' && Math.random() < 0.4 || !this.project.thumb) this.project.thumb = this.snap(); await db.put('projects', clone(this.project)); } catch (e) { toast('لم يُحفظ المشروع: ' + e.message, true); } }
  snap() { try { this.view.draw(); const c = document.createElement('canvas'); c.width = 320; c.height = 180; const s = this.film.stage.renderer.domElement, k = Math.max(320 / s.width, 180 / s.height); c.getContext('2d').drawImage(s, (320 - s.width * k) / 2, (180 - s.height * k) / 2, s.width * k, s.height * k); return c.toDataURL('image/jpeg', 0.72); } catch { return this.project.thumb; } }

  // ---------------------------------------------------------------- selection
  select(type, id) { const same = this.sel?.id === id; this.sel = id ? { type, id } : null; this.selItem = null; this.drawing = null; this.view.endPose(); this.panelTab = same ? this.panelTab : null; if (id) this.section = null; else this.section ||= 'cast'; this.refresh(); if (type === 'actor' && !same) this.showActor(); }
  selObj() { const s = this.sel; if (!s || !this.scene) return null; const l = { actor: 'actors', prop: 'props', lamp: 'lamps' }[s.type]; const d = this.scene[l].find((x) => x.id === s.id); return d ? { type: s.type, d } : null; }
  /** kinds: move block pose look face speech reach (owned by an actor), shot title sound */
  /** Brings the selected actor into the free view when it is out of frame, or closer when asked. */
  showActor(r) { const a = this.sel?.type === 'actor' && this.film.actors.get(this.sel.id), v = this.view; if (!a || this.playing) return; if (r) v.leaveCam(); if (v.mode !== 'free') return; this.film.evaluate(this.time); const p = a.joint('chest').clone(), q = p.clone().project(this.film.stage.camera); if (r || q.z > 1 || Math.abs(q.x) > 0.85 || Math.abs(q.y) > 0.85) { v.focus(p.setY(p.y - 0.12), r || Math.min(6, Math.max(3, v.free.r))); const c = v.freeCam(); v.free.r = Math.max(1.2, Math.min(v.free.r, this.film.stage.clearView(c.t, c.p).distanceTo(c.t))); } }
  selectItem(kind, id, owner) { this.selItem = { kind, id, owner }; this.drawing = null; if (owner) { const t = this.scene.actors.some((a) => a.id === owner) ? 'actor' : 'prop'; if (this.sel?.id !== owner) this.view.endPose(); this.sel = { type: t, id: owner }; this.section = null; } else { this.sel = null; this.section = { shot: 'camera', title: 'titles', sound: 'sound' }[kind]; } this.refresh(); }
  listOf(kind, owner) { const S = this.scene; if (kind === 'shot') return S.shots; if (kind === 'title') return S.titles; if (kind === 'sound') return S.sounds; const o = S.actors.find((a) => a.id === owner) || S.props.find((a) => a.id === owner); return o?.[{ move: 'moves', block: 'blocks', pose: 'poses', look: 'looks', face: 'faces', speech: 'speech', reach: 'reach' }[kind]]; }
  findItem(i = this.selItem) { return i && this.listOf(i.kind, i.owner)?.find((x) => x.id === i.id); }
  removeSelected() { if (this.selItem && this.findItem()) { const { kind, owner, id } = this.selItem; this.edit(() => { const l = this.listOf(kind, owner); l.splice(l.findIndex((x) => x.id === id), 1); this.selItem = null; }); } else if (this.sel) { const { id } = this.sel; this.view.endPose(); this.edit((s) => { for (const k of ['actors', 'props', 'lamps']) s[k] = s[k].filter((x) => x.id !== id); this.sel = null; this.section = 'cast'; }); } }
  duplicate() { const o = this.selObj(); if (!o) return; const d = clone(o.d); d.id = db.uid(); d.name = o.d.name; if (d.start) { d.start.x += 0.9; d.seed = Math.random() * 100; d.moves.forEach((m) => m.pts.forEach((p) => (p[0] += 0.9))); } else d.x += 1; this.edit((s) => { s[{ actor: 'actors', prop: 'props', lamp: 'lamps' }[o.type]].push(d); this.sel = { type: o.type, id: d.id }; }); }

  // ---------------------------------------------------------------- direct manipulation in the viewport
  tapView(e) {
    if (this.screen === 'lab') return this.lab.tap(e); if (this.playing) return this.pause(); if (this.view.mode === 'cam') { return this.view.setMode('free'); }
    if (this.drawing) { const p = this.view.groundAt(e); if (p) this.addPoint(p); return; } if (this.placing) { const p = this.view.groundAt(e), f = this.placing; if (p) { this.placing = null; f(p); } return; }
    const hit = this.view.pick(e); if (hit) this.select(...hit); else if (this.sel) this.select(null, null);
  }
  dragObj([type, id], e) {
    const o = this.selObj()?.d; if (!o) return null; const L = o.start || o, y = type === 'lamp' ? this.film.stage.floor + o.y : this.film.stage.ground(L.x, L.z) ?? 0; const p0 = this.view.onPlane(e, y); if (!p0) return null; const x0 = L.x, z0 = L.z, moves = o.moves?.length ? clone(o.moves) : null; const atStart = !moves || this.time <= Math.min(...moves.map((m) => m.t0)); if (type === 'actor' && !atStart) return null;
    return { start: () => this.mark(), move: (ev) => { const p = this.view.onPlane(ev, y); if (!p || p.distanceTo(p0) > 60) return; L.x = +(x0 + p.x - p0.x).toFixed(3); L.z = +(z0 + p.z - p0.z).toFixed(3); if (type === 'actor') this.film.actors.get(id)?.solve(); else if (type === 'prop') this.film.props.get(id)?.solve(); else this.view.icons.children.forEach((m) => { if (m.userData.sel[1] === id) m.position.set(L.x, y, L.z); }); }, end: () => this.changed() };
  }
  dragPoint(m, i) { return { start: () => this.mark(), move: (e) => { const p = this.view.groundAt(e); if (!p) return; m.pts[i] = [+p.x.toFixed(3), +p.z.toFixed(3)]; this.retime(m); (this.film.actors.get(this.sel?.id) || this.film.props.get(this.sel?.id))?.solve(); this.view.refresh(); }, end: () => this.changed(), tap: () => this.selectItem('move', m.id, this.sel?.id) }; }
  startDrawing() { const o = this.selObj(); if (!o) return; this.pause(); this.view.leaveCam(); this.mark(); const last = o.d.moves.filter((m) => m.t0 <= this.time).sort((a, b) => a.t0 - b.t0).pop(); const t0 = last && last.t1 > this.time ? last.t1 : this.time; this.drawing = { id: db.uid(), t0: +t0.toFixed(2), t1: t0 + 0.1, pts: [], gait: this.gait || 'auto', speed: this.carSpeed || 25 }; this.drawOwner = o; this.refresh(); toast(o.type === 'actor' ? 'المس الأرض لتحدد أين يمشي' : 'المس الأرض لترسم المسار'); }
  addPoint(p) { const m = this.drawing, o = this.drawOwner; if (!m.pts.length) o.d.moves.push(m); m.pts.push([+p.x.toFixed(3), +p.z.toFixed(3)]); this.retime(m, true); this.scene.dur = Math.max(this.scene.dur, Math.ceil(m.t1 + 0.5)); this.film.sync(this.scene).then(() => this.view.refresh()); this.timeline.render(); this.view.refresh(); this.refreshPanel(); }
  finishDrawing() { const m = this.drawing; this.drawing = null; if (!m) return; if (!m.pts.length) { this.undoS.pop(); this.refresh(); return; } this.selItem = { kind: 'move', id: m.id, owner: this.sel?.id }; this.changed(); this.view.refresh(); }
  /** Gives a path the time it really needs at the chosen pace. */
  retime(m, force) { const o = this.selObj(); if (!o || (m.fixed && !force)) return; const pts = this.fromOf(o.d, m); let L = 0; const all = [pts, ...m.pts]; for (let i = 1; i < all.length; i++) L += Math.hypot(all[i][0] - all[i - 1][0], all[i][1] - all[i - 1][1]) * (all.length > 2 ? 1.03 : 1); const f = o.d.female, G = { stroll: f ? 0.93 : 0.69, walk: f ? 1.21 : 1.01, walk_slow: 0.7, walk_fast: 1.5, jog: 2.3, run: 2.85, sprint: 5.5, walk_drunk: 0.7, walk_injured: 0.6, walk_cool: 1.05, run_injured: 1.9, crouch_walk: 1, carry_walk: 1, zombie_walk: 0.6, swim: 1 }; const v = o.type === 'prop' ? (m.speed || 25) / 3.6 : (G[m.gait] || 1.15) * (o.d.scale || 1); m.t1 = +(m.t0 + Math.max(0.5, L / v + 0.35)).toFixed(2); }
  fromOf(d, m) { const prev = d.moves.filter((x) => x !== m && x.t0 < m.t0 && x.pts.length).sort((a, b) => a.t0 - b.t0).pop(); return prev ? prev.pts[prev.pts.length - 1] : [d.start?.x ?? d.x, d.start?.z ?? d.z]; }
  /** Where to put something new: in front of the free view */
  spot(size = 0.8) { const R = Math.max(0.8, size * 0.5 + 0.9), v = this.view, p = v.free.t.clone(), st = this.film.stage; const taken = [...this.scene.actors.map((a) => a.start), ...this.scene.props.map((p) => ({ x: p.x, z: p.z, r: (PROPS[p.model]?.size || 1) * 0.5 * (p.scale || 1) }))]; for (let k = 0; k < 12 && taken.some((s) => Math.hypot(s.x - p.x, s.z - p.z) < R + (s.r || 0)); k++) { p.x += Math.cos(v.free.yaw) * R * 1.1 * (k % 2 ? 1 : -1) * (k + 1); p.z -= Math.sin(v.free.yaw) * R * 1.1 * (k % 2 ? 1 : -1) * (k + 1); } return [+p.x.toFixed(2), +p.z.toFixed(2), v.free.yaw]; }

  // ---------------------------------------------------------------- time
  seek(t) { this.time = Math.max(0, Math.min(this.scene?.dur || 0, t)); this.view.dirty = true; if (this.playing) this.play(); else this.timeline.head(!this.timeline.scr); }
  toggle() { this.playing ? this.pause() : this.play(); }
  async play(all) { if (!this.scene || this.screen !== 'edit') return; if (this.time >= this.scene.dur - 0.05) this.time = 0; if (all) { this.view.setMode('cam'); this.playAll = true; } const my = (this.playing = {}); this.view.endPose(); this.refreshBar(); await this.syncing; if (this.playing !== my) return; const clock = await this.film.startSound(this.time).catch(() => null); if (this.playing !== my) return; const t0 = performance.now(), s0 = this.time; my.clock = clock || (() => s0 + (performance.now() - t0) / 1000); }
  pause() { if (!this.playing) return; this.playing = null; this.playAll = false; this.film.stopSound(); this.refreshBar(); this.view.dirty = true; this.timeline.head(); }
  tick() { const p = this.playing; if (this.screen === 'lab') return this.lab.tick(); if (!p?.clock) return; let t = p.clock(); if (t >= this.scene.dur) { if (this.playAll && this.si + 1 < this.project.scenes.length) { const i = this.si + 1; this.pause(); this.enterScene(i).then(() => { this.view.setMode('cam'); this.play(true); }); return; } this.time = this.loopPlay ? 0 : this.scene.dur; const l = this.loopPlay; this.pause(); if (l) this.play(); return; } this.time = Math.max(0, t); this.timeline.head(true); }

  // ---------------------------------------------------------------- chrome
  buildChrome() {
    this.bar = $('.top'); this.vbar = $('.vbar'); this.nav = $('.nav'); this.panel = $('.panel'); this.refreshBar();
  }
  refreshBar() {
    if (!this.bar) return; const p = this.project; if (this.screen !== 'edit' || !p) return; const S = this.scene;
    put(this.bar, ibtn('الرئيسية', 'arrow-right', () => this.home()), h('button.scn', { onclick: () => this.scenes() }, h('b', p.name), h('small', S.name, ic('chevron-down'))), h('span.gap'), ibtn('تراجع', 'undo-2', () => this.undo(), this.undoS.length ? '' : 'off'), ibtn('إعادة', 'redo-2', () => this.redo(), this.redoS.length ? '' : 'off'), ibtn('عرض الفيلم كاملا', 'monitor-play', () => { this.pause(); (this.si ? this.enterScene(0) : Promise.resolve((this.time = 0))).then(() => this.play(true)); }), btn('تصدير', 'download', () => { this.pause(); exportDialog(this); }, 'main sm'));
    const cam = this.view?.mode === 'cam', shot = this.film.shotAt(this.time);
    put(this.vbar, h('div.seg', h('button', { class: cam ? '' : 'on', onclick: () => this.view.setMode('free') }, 'عرض حر'), h('button', { class: cam ? 'on' : '', onclick: () => { if (!S.shots.length) return toast('لا توجد لقطات بعد. اضبط الزاوية ثم اضغط «صوّر من هنا»'); this.finishDrawing(); this.view.endPose(); this.view.setMode('cam'); this.view.dirty = true; } }, 'الكاميرا')), h('span.gap'), this.drawing ? btn('إنهاء المسار', 'check', () => this.finishDrawing(), 'main sm') : !cam && !this.playing && btn('صوّر من هنا', 'camera', () => this.shootHere(), 'glass sm'), !cam && ibtn('إعادة العرض للمشهد', 'locate-fixed', () => this.homeView(), 'glass'));
    void shot; this.timeline?.transport();
  }
  refresh() { if (this.screen !== 'edit') return; this.refreshBar(); put(this.nav, ...SECTIONS.map(([k, i, l]) => h('button', { class: this.section === k ? 'on' : '', onclick: () => { this.sel = null; this.view.endPose(); if (this.drawing) this.finishDrawing(); if (this.section === k && !this.selItem) { document.body.classList.toggle('sheet-off'); } else document.body.classList.remove('sheet-off'); this.selItem = null; this.section = k; this.refresh(); } }, ic(i), h('span', l)))); this.refreshPanel(); this.timeline.render(); this.view.refresh(); requestAnimationFrame(() => this.view.resize()); }
  refreshPanel() { const top = this.panel.scrollTop, key = JSON.stringify([this.section, this.sel?.id, this.panelTab, this.selItem?.id]); put(this.panel, ...[panels(this)].flat().filter(Boolean)); this.panel.scrollTop = key === this.panelKey ? top : 0; this.panelKey = key; }
  /** Adds a camera at the current free view, or a new position to the selected shot. */
  shootHere() { panels.shoot(this); }

  scenes() {
    const p = this.project; const body = h('div'); const d = dialog('مشاهد الفيلم', body, [['إغلاق', null]]); const draw = () => put(body, h('div.menu', p.scenes.map((s, i) => h('div.srow', { class: i === this.si ? 'on' : '' }, h('button.sname', { onclick: () => { d.close(); this.enterScene(i); } }, h('b', `${i + 1}. ${s.name}`), h('small', fmtT(s.dur))), ibtn('تقديم المشهد', 'arrow-up', () => { if (!i) return; this.swap(i, i - 1); draw(); }), ibtn('إعادة التسمية', 'pencil', async () => { const n = await ask('اسم المشهد', s.name); if (n) { this.mark(); s.name = n; this.changed(); draw(); } }), ibtn('تكرار المشهد', 'copy', () => { this.mark(); const c = clone(s); c.id = db.uid(); c.name += ' (نسخة)'; p.scenes.splice(i + 1, 0, c); this.refresh(); this.saveSoon(); draw(); }), ibtn('حذف المشهد', 'trash-2', async () => { if (p.scenes.length < 2) return toast('لا يمكن حذف المشهد الوحيد'); if (!(await confirmBox('حذف المشهد؟', `سيُحذف «${s.name}». يمكنك التراجع بعدها.`, 'حذف'))) return; this.mark(); p.scenes.splice(i, 1); if (this.si >= i) this.si = Math.max(0, this.si - 1); d.close(); this.enterScene(this.si); }))), btn('مشهد جديد', 'plus', () => { this.mark(); p.scenes.push(newScene('المشهد ' + (p.scenes.length + 1), this.scene.place)); d.close(); this.enterScene(p.scenes.length - 1).then(() => { this.section = 'place'; this.refresh(); }); }, 'main')), h('div.two', select('أبعاد الصورة', Object.keys(ASPECTS).map((a) => [a, { '16:9': '16:9 عريض', '2.39:1': '2.39:1 سينما', '9:16': '9:16 طولي', '1:1': '1:1 مربع', '4:3': '4:3 كلاسيكي' }[a]]), p.aspect, (v) => { p.aspect = v; this.view.resize(); this.saveSoon(); }), select('جودة العرض أثناء العمل', [['low', 'سريعة'], ['mid', 'متوازنة'], ['high', 'عالية']], this.film.stage.quality, (v) => { localStorage.q = v; this.film.stage.setQuality(v); this.view.resize(); }))); draw();
  }
  swap(a, b) { this.mark(); const s = this.project.scenes; [s[a], s[b]] = [s[b], s[a]]; if (this.si === a) this.si = b; else if (this.si === b) this.si = a; this.refresh(); this.saveSoon(); }

  async openLab(id) { this.pause(); await this.saveNow(); this.back2 = this.screen === 'edit' ? 'edit' : 'home'; this.setScreen('lab'); await this.lab.enter(id); }
  async leaveLab() { this.lab.leave(); if (this.back2 === 'edit' && this.project) { this.setScreen('edit'); this.refresh(); await this.sync(); this.homeView(); } else this.home(); }
  back() { const d = [...document.querySelectorAll('dialog[open]')].pop(); if (d) { if (!d.dataset.lock) d.close(); return 'true'; } if (this.screen === 'lab') { this.leaveLab(); return 'true'; } if (this.screen === 'edit') { if (this.drawing) this.finishDrawing(); else if (this.sel || this.selItem) this.select(null, null); else this.home(); return 'true'; } return 'false'; }
}
export { thumbOf, SOUNDS, THREE };
try { window.app = new App(); } catch (e) { console.error(e); document.body.dataset.screen = 'home'; put($('.home'), h('div.empty', h('p', 'تعذر تشغيل العرض ثلاثي الأبعاد على هذا الجهاز. حدّث «Android System WebView» من متجر Play ثم أعد المحاولة.'), h('small', { dir: 'ltr' }, e.message))); }
