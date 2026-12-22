// Turns an actor's timeline (moves + motion blocks) into a pure function of
// time: where the actor stands and which motions blend at any instant. No
// state is kept between frames, so scrubbing and exporting are exact.

export const GAITS = [
  // [clip, reference speed m/s for male, female]
  ['stroll', 0.69, 0.93], ['walk', 1.01, 1.21], ['walk_fast', 1.5, 1.53], ['jog', 2.41, 2.27], ['run', 2.88, 2.77], ['sprint', 5.84, 5.38],
];
export function gaitFor(speed, female) {
  let best = GAITS[0], d = 1e9;
  for (const g of GAITS) { const e = Math.abs(Math.log(Math.max(speed, 0.05) / g[female ? 2 : 1])); if (e < d) { d = e; best = g; } }
  return best[0];
}

const TAU = Math.PI * 2;
export const wrap = (a) => { a = (a + Math.PI) % TAU; return (a < 0 ? a + TAU : a) - Math.PI; };
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
export const smooth = (k) => { k = clamp(k, 0, 1); return k * k * (3 - 2 * k); };

/** Catmull-Rom path through points, sampled by distance. */
export class Path {
  constructor(pts) {
    const P = pts.filter((p, i) => !i || Math.hypot(p[0] - pts[i - 1][0], p[1] - pts[i - 1][1]) > 0.02);
    this.s = [0]; this.p = [P[0]];
    for (let i = 0; i + 1 < P.length; i++) {
      const a = P[i - 1] || [2 * P[i][0] - P[i + 1][0], 2 * P[i][1] - P[i + 1][1]], b = P[i], c = P[i + 1], d = P[i + 2] || [2 * c[0] - b[0], 2 * c[1] - b[1]];
      const n = P.length === 2 ? 1 : 16;
      for (let k = 1; k <= n; k++) {
        const t = k / n, t2 = t * t, t3 = t2 * t;
        const f = (x) => 0.5 * (2 * b[x] + (c[x] - a[x]) * t + (2 * a[x] - 5 * b[x] + 4 * c[x] - d[x]) * t2 + (3 * b[x] - a[x] - 3 * c[x] + d[x]) * t3);
        const q = [f(0), f(1)], l = this.p[this.p.length - 1];
        this.s.push(this.s[this.s.length - 1] + Math.hypot(q[0] - l[0], q[1] - l[1])); this.p.push(q);
      }
    }
    this.length = this.s[this.s.length - 1];
  }
  at(d) {
    d = clamp(d, 0, this.length); let a = 0, b = this.s.length - 1;
    while (b - a > 1) { const m = (a + b) >> 1; if (this.s[m] <= d) a = m; else b = m; }
    const k = b === a ? 0 : (d - this.s[a]) / (this.s[b] - this.s[a] || 1), p = this.p[a], q = this.p[b];
    return [p[0] + (q[0] - p[0]) * k, p[1] + (q[1] - p[1]) * k];
  }
  heading(d) { const e = 0.18, a = this.at(d - e), b = this.at(d + e); return Math.atan2(b[0] - a[0], b[1] - a[1]); }
}

/** Distance share 0..1 for time share, speeding up and slowing down over `r` of the time. */
function travelShare(u, r) {
  u = clamp(u, 0, 1); if (r <= 0) return u;
  const v = 1 / (1 - r); // cruise speed
  if (u < r) return (v * u * u) / (2 * r);
  if (u > 1 - r) return 1 - (v * (1 - u) * (1 - u)) / (2 * r);
  return v * (u - r / 2);
}

/**
 * @param actor  timeline data
 * @param clip   (name) => { duration, loop, hasRoot, travel, yaw, rootAt(t), stride } | null
 */
export function solveActor(actor, clip) {
  const female = !!actor.female;
  const blocks = (actor.blocks || []).filter((b) => !b.upper && clip(b.clip)).sort((a, b) => a.t0 - b.t0);
  const moves = (actor.moves || []).filter((m) => m.pts?.length && m.t1 > m.t0).sort((a, b) => a.t0 - b.t0);

  // ---- where the actor stands
  const roots = [];
  const ev = [...moves.map((m) => ({ t0: m.t0, t1: m.t1, m })), ...blocks.filter((b) => clip(b.clip).hasRoot && b.root !== false).map((b) => ({ t0: b.t0, t1: b.t0 + b.dur, b }))].sort((a, b) => a.t0 - b.t0);
  let cur = { x: actor.start?.x || 0, z: actor.start?.z || 0, yaw: actor.start?.yaw || 0 };
  for (let i = 0; i < ev.length; i++) {
    const e = ev[i], end = Math.min(e.t1, ev[i + 1]?.t0 ?? Infinity);
    const seg = { t0: e.t0, t1: end, from: cur };
    if (e.m) {
      seg.path = new Path([[cur.x, cur.z], ...e.m.pts]); seg.m = e.m; seg.dur = e.t1 - e.t0;
      if (seg.path.length < 0.05) { seg.path = null; }
      seg.ramp = Math.min(0.35, 0.45 / seg.dur);
    } else { seg.b = e.b; seg.c = clip(e.b.clip); }
    seg.at = (t) => rootIn(seg, t);
    roots.push(seg); cur = rootIn(seg, end, true);
  }
  function rootIn(seg, t, final) {
    const f = seg.from, dt = t - seg.t0;
    if (seg.path) {
      const u = travelShare(dt / seg.dur, seg.ramp), d = u * seg.path.length, p = seg.path.at(d);
      let yaw = seg.path.heading(d); if (seg.m.back) yaw += Math.PI;
      const turn = 0.45;
      if (dt < turn && !seg.m.back) yaw = f.yaw + wrap(yaw - f.yaw) * smooth(dt / turn);
      if (seg.m.endYaw != null) yaw += wrap(seg.m.endYaw - yaw) * smooth((dt - seg.dur + turn) / turn);
      return { x: p[0], z: p[1], yaw, dist: d, speed: seg.path.length / seg.dur };
    }
    if (seg.m) { const y = seg.m.endYaw; return { x: f.x, z: f.z, yaw: y == null ? f.yaw : f.yaw + wrap(y - f.yaw) * smooth(dt / Math.min(seg.dur, 0.8)) }; }
    // root motion of a clip, looped if needed
    const c = seg.c, b = seg.b; let ct = Math.max(0, dt) * (b.speed || 1) + (b.offset || 0);
    let x = 0, z = 0, yaw = 0; const L = c.duration;
    const compose = (r) => { const s = Math.sin(yaw), k = Math.cos(yaw); x += r[0] * k + r[1] * s; z += -r[0] * s + r[1] * k; yaw += r[2]; };
    if (c.loop && ct > L) { const n = Math.floor(ct / L); for (let i = 0; i < Math.min(n, 400); i++) compose([c.travel[0], c.travel[2], c.yaw]); ct -= n * L; }
    compose(c.rootAt(Math.min(ct, L)));
    const o = c.rootAt(b.offset || 0); x -= o[0]; z -= o[1]; yaw -= o[2];
    const s = Math.sin(f.yaw), k = Math.cos(f.yaw);
    return { x: f.x + x * k + z * s, z: f.z - x * s + z * k, yaw: f.yaw + yaw };
  }
  const end = cur;
  const start = { x: actor.start?.x || 0, z: actor.start?.z || 0, yaw: actor.start?.yaw || 0 };
  const rootAt = (t) => {
    let last = null; for (const s of roots) { if (s.t0 <= t) last = s; else break; }
    if (!last) return start;
    return rootIn(last, Math.min(t, last.t1));
  };

  // ---- which motions play
  const cuts = new Set([0]);
  for (const b of blocks) { cuts.add(b.t0); cuts.add(b.t0 + b.dur); }
  for (const m of moves) { cuts.add(m.t0); cuts.add(m.t1); }
  const T = [...cuts].sort((a, b) => a - b), poses = [];
  const idle = clip(actor.idle || 'idle') ? actor.idle || 'idle' : null;
  for (let i = 0; i < T.length; i++) {
    const t = T[i] + 1e-6; let src = null;
    for (const b of blocks) if (b.t0 <= t && t < b.t0 + b.dur) src = b;
    if (src) src = { key: src, k: 'clip', b: src, c: clip(src.clip), t0: src.t0, fade: src.fade ?? 0.35 };
    else {
      const m = moves.filter((m) => m.t0 <= t && t < m.t1).pop();
      const seg = m && roots.find((r) => r.m === m && r.path);
      if (seg) {
        const sp = seg.path.length / seg.dur; const g = m.gait && m.gait !== 'auto' ? m.gait : gaitFor(sp, female);
        const c = clip(g) || clip('walk');
        if (c) src = { key: m, k: 'loco', c, clip: g, seg, t0: m.t0, fade: 0.3 };
      }
      if (!src) {
        // after a block that ends seated / crouched / lying, keep its last frame
        const prev = blocks.filter((b) => b.t0 + b.dur <= t).pop(); const later = moves.filter((m) => m.t1 <= t).pop();
        if (prev?.hold && !(later && later.t0 > prev.t0)) src = { key: prev, k: 'clip', b: prev, c: clip(prev.clip), t0: prev.t0, fade: 0 };
        else if (idle) src = { key: 'idle', k: 'idle', c: clip(idle), clip: idle, t0: 0, fade: 0.4 };
      }
    }
    if (!src) continue;
    const l = poses[poses.length - 1];
    if (l && l.src.key === src.key) continue;
    poses.push({ t0: T[i], src });
  }
  const phase = (actor.seed || 0) % 7;
  /** clip-local time of a source at scene time t */
  const local = (src, t) => {
    const c = src.c, L = c.duration; let x;
    if (src.k === 'loco') { const r = src.seg.at(t); x = ((r.dist || 0) / (c.stride || 1.2)) * L; if (src.seg.m.back) x = -x; return ((x % L) + L) % L; }
    if (src.k === 'idle') return (t + phase) % L;
    x = (t - src.t0) * (src.b.speed || 1) + (src.b.offset || 0);
    if (src.b.freeze) return src.b.offset || 0;
    return c.loop ? ((x % L) + L) % L : clamp(x, 0, L);
  };
  /** Fills `out` with up to 2 layers [{c, t, w}] */
  const layersAt = (t) => {
    let i = poses.length - 1; while (i > 0 && poses[i].t0 > t) i--;
    const p = poses[i]; if (!p) return [];
    const cur2 = { c: p.src.c, t: local(p.src, t), w: 1, src: p.src };
    const prev = poses[i - 1]; const fade = Math.min(p.src.fade, i + 1 < poses.length ? (poses[i + 1].t0 - p.t0) * 0.9 : 9);
    if (!prev || t - p.t0 >= fade || fade <= 0) return [cur2];
    return [{ c: prev.src.c, t: local(prev.src, t), w: 1, src: prev.src }, { ...cur2, w: smooth((t - p.t0) / fade) }];
  };
  return { rootAt, layersAt, roots, poses, end, start };
}

/** Interpolates keyed values. keys: [{t, v:[...] , ease}] sorted by t. */
export function keyAt(keys, t, ease = 'smooth') {
  if (!keys.length) return null;
  if (t <= keys[0].t) return keys[0].v; const L = keys[keys.length - 1]; if (t >= L.t) return L.v;
  let i = 1; while (keys[i].t < t) i++;
  const a = keys[i - 1], b = keys[i]; let k = (t - a.t) / (b.t - a.t); const e = b.ease || ease;
  if (e === 'hold') return a.v; if (e === 'smooth') k = smooth(k); else if (e === 'in') k *= k; else if (e === 'out') k = 1 - (1 - k) * (1 - k);
  return a.v.map((x, n) => x + (b.v[n] - x) * k);
}
