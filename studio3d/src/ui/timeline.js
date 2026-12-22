// Multi-track timeline. Time runs left to right, as in every video editor.
import { h, put, ic, ibtn, fmtT, slider, dialog } from './util.js';
import { CLIPS } from '../catalog.js';
import { SOUNDS } from '../film.js';
const EX = { neutral: 'محايد', happy: 'سعيد', sad: 'حزين', angry: 'غاضب', surprised: 'متفاجئ', afraid: 'خائف', disgusted: 'مشمئز', custom: 'وجه خاص' };
export const clipName = (n) => (n === '@phys' ? 'سقوط فيزيائي' : CLIPS[n]?.name || (n.startsWith('own:') ? n.slice(4) : n.startsWith('u:') ? 'حركة مستوردة' : n));
const GN = { auto: 'سير', stroll: 'تمشٍّ', walk: 'مشي', walk_fast: 'مشي سريع', jog: 'هرولة', run: 'جري', sprint: 'عدو' };

export class Timeline {
  constructor(app, el) {
    this.app = app; this.px = 46; this.el = el; this.tr = h('div.trans'); this.sc = h('div.tlsc', { dir: 'ltr' }); this.in = h('div.tlin'); this.ph = h('div.ph', h('i')); this.sc.append(this.in); el.append(this.tr, this.sc);
    const scrub = (e) => { const r = this.in.getBoundingClientRect(); app.seek((e.clientX - r.left - 78) / this.px); };
    this.sc.addEventListener('pointerdown', (e) => { const R = e.target.closest('.ruler,.ph'); if (!R) return; e.preventDefault(); this.sc.setPointerCapture(e.pointerId); const was = app.playing; app.pause(); this.scr = !!was || true; scrub(e); }); this.sc.addEventListener('pointermove', (e) => { if (this.scr) scrub(e); }); for (const n of ['pointerup', 'pointercancel']) this.sc.addEventListener(n, () => (this.scr = false));
    this.in.addEventListener('click', (e) => { if (e.target.classList.contains('lane') && !this.scr) { scrub(e); app.selItem && ((app.selItem = null), app.refresh()); } });
  }
  transport() {
    const a = this.app, s = a.scene; if (!s) return; put(this.tr, ibtn(a.playing ? 'إيقاف' : 'تشغيل', a.playing ? 'pause' : 'play', () => a.toggle(), 'pl'), ibtn('إلى البداية', 'skip-back', () => a.seek(0), 'flip'), (this.clock = h('span.clock', { dir: 'ltr' }, fmtT(a.time))), h('button.dur', { onclick: () => this.duration() }, 'المدة ', h('bdi', fmtT(s.dur)), ic('pencil')), h('span.gap'), ibtn('تصغير الخط الزمني', 'zoom-out', () => this.zoom(1 / 1.4)), ibtn('تكبير الخط الزمني', 'zoom-in', () => this.zoom(1.4)));
  }
  duration() { const s = this.app.scene; let v = s.dur; dialog('مدة المشهد', slider('بالثواني', s.dur, 1, 120, 0.5, (x) => (v = x)), [['إلغاء', null], ['حفظ', () => this.app.edit(() => { s.dur = v; if (this.app.time > v) this.app.time = v; }), 'main']]); }
  zoom(k) { const a = this.app, x = a.time * this.px - this.sc.scrollLeft; this.px = Math.max(8, Math.min(240, this.px * k)); this.render(); this.sc.scrollLeft = a.time * this.px - x; }
  head(follow) { const a = this.app; if (this.clock) this.clock.textContent = fmtT(a.time); for (const e of a.panel.querySelectorAll('.tnow')) e.textContent = fmtT(a.time); this.ph.style.transform = `translateX(${78 + a.time * this.px}px)`; if (follow) { const x = a.time * this.px, w = this.sc.clientWidth - 78; if (x < this.sc.scrollLeft || x > this.sc.scrollLeft + w * 0.92) this.sc.scrollLeft = x - w * 0.15; } }
  render() {
    const a = this.app, S = a.scene; if (!S || a.screen !== 'edit') return; this.transport(); const W = S.dur * this.px; const rows = []; const top = this.sc.scrollTop, left = this.sc.scrollLeft;
    const step = this.px > 90 ? 0.5 : this.px > 34 ? 1 : this.px > 16 ? 2 : 5; const ticks = []; for (let t = 0; t <= S.dur + 0.01; t += step) ticks.push(h('i', { style: { left: t * this.px + 'px' } }, t % (step * (this.px > 60 ? 1 : 2)) < 0.01 ? String(+t.toFixed(1)) : '')); rows.push(h('div.ruler', h('b'), h('div.rl', { style: { width: W + 'px' } }, ticks)));
    const row = (label, icon, on, items, sel, cls = '') => rows.push(h('div.row', { class: (sel ? 'on ' : '') + cls }, h('button.lb', { onclick: on, title: label }, ic(icon), h('span', { dir: 'auto' }, label)), h('div.lane', { style: { width: W + 'px' } }, items)));
    const it = (kind, x, name, owner, t0 = x.t0, dur = x.dur) => this.item(kind, x, name, owner, t0, dur);
    row('الكاميرا', 'video', () => { a.selItem = null; a.sel = null; a.section = 'camera'; a.refresh(); }, S.shots.map((s, i) => it('shot', s, `${i + 1}. ${{ free: s.keys.length > 1 ? 'متحركة' : 'ثابتة', orbit: 'دوران', follow: 'متابعة' }[s.mode]} ${s.mode === 'free' ? s.keys[0].lens : s.lens || 35}`)), a.section === 'camera');
    for (const c of S.actors) { const on = a.sel?.id === c.id; row(c.name, 'user', () => a.select('actor', c.id), [...c.moves.map((m) => it('move', m, GN[m.gait] || clipName(m.gait), c.id, m.t0, m.t1 - m.t0)), ...c.blocks.map((b) => it('block', b, clipName(b.clip), c.id))], on); if (c.speech.length || on) row('الحوار', 'message-circle', () => { a.select('actor', c.id); a.panelTab = 'speech'; a.refreshPanel(); }, c.speech.map((s) => it('speech', s, s.text || 'صوت', c.id)), on, 'sub'); if (on) { row('الوجه', 'smile', () => { a.panelTab = 'face'; a.refreshPanel(); }, c.faces.map((f) => it('face', f, EX[f.expr] || EX.custom, c.id)), on, 'sub'); row('النظر واليد', 'eye', () => { a.panelTab = 'look'; a.refreshPanel(); }, [...c.looks.map((l) => it('look', l, 'ينظر', c.id)), ...c.reach.map((l) => it('reach', l, 'يمد يده', c.id))], on, 'sub'); if (c.poses.length) row('الوضعيات', 'bone', () => { a.panelTab = 'pose'; a.refreshPanel(); }, c.poses.map((p) => it('pose', p, '', c.id, p.t, 0)), on, 'sub'); } }
    for (const p of S.props) if (p.moves?.length || a.sel?.id === p.id) row(p.name, 'box', () => a.select('prop', p.id), (p.moves || []).map((m) => it('move', m, 'حركة', p.id, m.t0, m.t1 - m.t0)), a.sel?.id === p.id);
    if (S.sounds.length) row('الصوت', 'music', () => { a.selItem = null; a.sel = null; a.section = 'sound'; a.refresh(); }, S.sounds.map((s) => it('sound', s, s.name || SOUNDS[s.src.slice(2)] || 'صوت')), a.section === 'sound'); if (S.titles.length) row('النصوص', 'type', () => { a.selItem = null; a.sel = null; a.section = 'titles'; a.refresh(); }, S.titles.map((s) => it('title', s, s.text)), a.section === 'titles');
    put(this.in, ...rows, this.ph); this.in.style.width = W + 78 + 40 + 'px'; this.sc.scrollTop = top; this.sc.scrollLeft = left; this.head();
  }
  item(kind, x, name, owner, t0, dur) {
    const a = this.app, on = a.selItem?.id === x.id, px = this.px; const el = h('button.it.k-' + kind, { class: on ? 'on' : '', style: { left: t0 * px + 'px', width: kind === 'pose' ? '' : Math.max(10, dur * px - 2) + 'px' }, 'aria-label': name || 'وضعية' }, h('span', { dir: 'auto' }, name)); if (on && kind !== 'pose') el.append(h('i.hl'), h('i.hr'));
    if (x.keys?.length > 1 && x.mode === 'free') for (const k of x.keys) el.append(h('u', { style: { left: k.t * px + 'px' } }));
    el.addEventListener('pointerdown', (e) => {
      e.stopPropagation(); if (a.selItem?.id !== x.id) { el.onclick = () => a.selectItem(kind, x.id, owner); return; } e.preventDefault(); el.setPointerCapture(e.pointerId); const mode = e.target.classList.contains('hl') ? 'l' : e.target.classList.contains('hr') ? 'r' : 'm', x0 = e.clientX, s0 = t0, d0 = dur; let moved = false, nt = s0, nd = d0; const snaps = this.snaps(x);
      const snap = (v) => { let b = v, bd = 7 / px; for (const s of snaps) if (Math.abs(s - v) < bd) { bd = Math.abs(s - v); b = s; } return +(b === v ? Math.round(v * 20) / 20 : b).toFixed(3); };
      el.onpointermove = (ev) => { const d = (ev.clientX - x0) / px; if (!moved && Math.abs(ev.clientX - x0) < 5) return; moved = true; if (mode === 'm') { nt = Math.max(0, snap(s0 + d)); const e2 = snap(s0 + d + d0); if (nt === Math.round((s0 + d) * 20) / 20 && e2 !== Math.round((s0 + d + d0) * 20) / 20) nt = Math.max(0, e2 - d0); } else if (mode === 'l') { nt = Math.max(0, Math.min(s0 + d0 - 0.2, snap(s0 + d))); nd = s0 + d0 - nt; } else nd = Math.max(0.2, snap(s0 + d0 + d) - s0); el.style.left = nt * px + 'px'; if (kind !== 'pose') el.style.width = Math.max(10, nd * px - 2) + 'px'; };
      el.onpointerup = el.onpointercancel = () => { el.onpointermove = null; el.onpointerup = el.onpointercancel = null; if (!moved) return; a.edit(() => this.apply(kind, x, nt, nd, mode, d0)); };
    });
    return el;
  }
  apply(kind, x, t0, dur, mode, d0) { if (kind === 'pose') { x.t = t0; return; } if (kind === 'move') { x.t0 = t0; x.t1 = +(t0 + dur).toFixed(3); if (mode !== 'm') x.fixed = true; } else { if (mode === 'l' && (kind === 'speech' || kind === 'sound')) x.offset = Math.max(0, (x.offset || 0) + t0 - x.t0); x.t0 = t0; x.dur = +dur.toFixed(3); if (kind === 'shot' && mode !== 'm') for (const k of x.keys) k.t = +(k.t * (dur / d0)).toFixed(3); } const S = this.app.scene; if (t0 + dur > S.dur) S.dur = Math.ceil((t0 + dur) * 2) / 2; }
  snaps(skip) { const S = this.app.scene, o = [0, S.dur, this.app.time]; const add = (l) => l.forEach((x) => { if (x !== skip) o.push(x.t0, x.t1 ?? x.t0 + x.dur); }); add(S.shots); add(S.titles); for (const c of S.actors) { add(c.moves); add(c.blocks); add(c.speech); } return o; }
}
