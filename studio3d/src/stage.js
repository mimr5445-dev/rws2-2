// Renderer, place, light and ground. Independent from the timeline.
import * as THREE from 'three';
import { GroundedSkybox } from 'three/examples/jsm/objects/GroundedSkybox.js';
import { initLoaders, loadGLB, loadHDRI, loadProp, base } from './assets.js';
import { placeById, HDRIS } from './catalog.js';
import { Post, LOOKS } from './post.js';

export const QUALITY = { low: { px: 0.75, sh: 1024, msaa: 0, dof: 0, bloom: false }, mid: { px: 1.25, sh: 2048, msaa: 4, dof: 24, bloom: true }, high: { px: 2, sh: 2048, msaa: 4, dof: 40, bloom: true }, film: { sh: 4096, msaa: 4, dof: 60, bloom: true } };
const DEG = Math.PI / 180;
export const defaultLight = () => ({ sky: null, sun: 1, env: 1, exposure: 1, az: null, el: null, warm: 0, fog: 0, lamps: 1, look: 'cinema', dark: 0 });

const noise = (() => { // smooth value noise for the terrain
  const h = (x, y) => { const s = Math.sin(x * 127.1 + y * 311.7) * 43758.5453; return s - Math.floor(s); }; const f = (t) => t * t * (3 - 2 * t);
  const n = (x, y) => { const i = Math.floor(x), j = Math.floor(y), u = f(x - i), v = f(y - j); return (h(i, j) * (1 - u) + h(i + 1, j) * u) * (1 - v) + (h(i, j + 1) * (1 - u) + h(i + 1, j + 1) * u) * v; };
  return (x, y, o = 4) => { let a = 0.5, s = 0; for (let k = 0; k < o; k++) { s += a * n(x, y); x = x * 2.03 + 17; y = y * 2.03 + 9; a *= 0.5; } return s; };
})();
const terrain = (flat) => (x, z) => { const r = Math.hypot(x, z), k = THREE.MathUtils.smoothstep(r, flat, flat + 45), m = THREE.MathUtils.smoothstep(r, 130, 420); return k * (noise(x * 0.018 + 5, z * 0.018 + 5) - 0.42) * 9 + m * Math.pow(noise(x * 0.0055 + 40, z * 0.0055 + 11, 5), 2) * 260 * (0.6 + 0.4 * Math.sin(Math.atan2(z, x) * 3 + 1)); };

export class Stage {
  constructor(canvas) {
    const r = this.renderer = new THREE.WebGLRenderer({ canvas, antialias: false, powerPreference: 'high-performance', preserveDrawingBuffer: false });
    r.shadowMap.enabled = true; r.shadowMap.type = THREE.PCFShadowMap; r.toneMapping = THREE.NoToneMapping; r.outputColorSpace = THREE.LinearSRGBColorSpace; // the grade pass writes display values itself
    r.info.autoReset = true; initLoaders(r); this.post = new Post(r); this.pm = new THREE.PMREMGenerator(r);
    this.scene = new THREE.Scene(); this.world = new THREE.Group(); this.scene.add(this.world); this.set = new THREE.Group(); this.world.add(this.set); this.overlay = new THREE.Group(); this.overlay.name = 'overlay'; this.scene.add(this.overlay);
    this.camera = new THREE.PerspectiveCamera(40, 16 / 9, 0.08, 900);
    const s = this.sun = new THREE.DirectionalLight(0xffffff, 3); s.castShadow = true; s.shadow.bias = -0.0002; s.shadow.normalBias = 0.025; s.shadow.radius = 2.2; this.scene.add(s, s.target); this.bounce = new THREE.HemisphereLight(0xc8d4e6, 0xa08a70, 0.5); this.scene.add(this.bounce); this.focus = new THREE.Vector3(); this.shadowR = 14;
    this.lamps = []; this.envs = new Map(); this.quality = 'mid'; this.lightData = defaultLight(); this.place = null; this.floor = 0; this.height = null; this.uneven = false;
    this.setQuality('mid');
  }
  setQuality(q) { this.quality = q; const Q = QUALITY[q]; if (this.sun.shadow.mapSize.x !== Q.sh) { this.sun.shadow.mapSize.set(Q.sh, Q.sh); this.sun.shadow.map?.dispose(); this.sun.shadow.map = null; } }
  resize(w, h, px) { const Q = QUALITY[this.quality]; const k = px ?? Math.min(Q.px || 1, window.devicePixelRatio || 1); this.renderer.setPixelRatio(1); const W = Math.max(2, Math.round((w * k) / 2) * 2), H = Math.max(2, Math.round((h * k) / 2) * 2); if (this.W === W && this.H === H) return; this.W = W; this.H = H; this.renderer.setSize(W, H, false); this.camera.aspect = W / H; this.camera.updateProjectionMatrix(); }

  // ---------------------------------------------------------------- place
  async loadPlace(id, light) {
    const p = placeById(id); this.placeToken = p; const g = new THREE.Group(); let height = null, uneven = false; const spots = [];
    if (p.kind === 'mesh') {
      const m = await loadGLB(p.file); g.add(m.scene); m.scene.traverse((o) => { if (!o.isMesh) return; o.castShadow = o.receiveShadow = true; for (const x of [o.material].flat()) { if (x.map) x.map.anisotropy = 4; if (p.id === 'city' && x.emissiveMap) x.emissiveIntensity = 1; if (x.transparent) o.castShadow = false; } });
      uneven = p.id === 'city';
    } else if (p.kind === 'village') { await this.buildVillage(p, g); height = terrain(p.id === 'desert' ? 26 : 52); uneven = true; }
    else if (p.kind === 'stage') this.buildCyc(g);
    if (this.placeToken !== p) return; // another place was chosen meanwhile
    this.set.removeFromParent(); this.dropSet(); this.set = g; this.world.add(g); this.place = p; this.floor = p.y || 0; g.updateMatrixWorld(true);
    this.height = height || (p.kind === 'mesh' ? this.scanHeight(g, this.floor) : null); this.uneven = uneven; this.spots = spots;
    for (const l of this.lamps) l.removeFromParent(); this.lamps = (p.lamps || []).map(([x, y, z, c, i], n) => { const l = new THREE.PointLight(c, i, 14, 1.8); l.position.set(x, y, z); l.userData.i = i; if (!n) { l.castShadow = true; l.shadow.mapSize.set(1024, 1024); l.shadow.bias = -0.003; l.shadow.normalBias = 0.03; l.shadow.radius = 4; } this.scene.add(l); return l; });
    await this.applyLight(light || this.lightData);
  }
  dropSet() { this.dome?.geometry.dispose(); this.dome = null; this.set.traverse((o) => { if (o.userData.own) { o.geometry?.dispose(); o.material?.dispose?.(); } }); }

  async tile(name, rep) { const t = await new THREE.TextureLoader().loadAsync(base + 'tex/' + name); t.wrapS = t.wrapT = THREE.RepeatWrapping; t.repeat.set(rep, rep); t.colorSpace = THREE.SRGBColorSpace; t.anisotropy = 8; return t; }

  async buildVillage(p, g) {
    const f = terrain(p.id === 'desert' ? 26 : 52); const N = 220, S = 1500; const geo = new THREE.PlaneGeometry(2, 2, N, N).rotateX(-Math.PI / 2); const P = geo.attributes.position, uv = geo.attributes.uv; const col = new Float32Array(P.count * 3);
    for (let i = 0; i < P.count; i++) { const w = (v) => Math.sign(v) * Math.pow(Math.abs(v), 2.3) * S * 0.5; const x = w(P.getX(i)), z = w(P.getZ(i)), y = f(x, z); P.setXYZ(i, x, y, z); uv.setXY(i, x / 3.2, z / 3.2); const n = noise(x * 0.05, z * 0.05), k = 0.72 + n * 0.5; col.set([k * 1.06, k * 0.98, k * 0.86], i * 3); }
    geo.setAttribute('color', new THREE.BufferAttribute(col, 3)); geo.computeVertexNormals();
    const map = await this.tile('desert.jpg', 1); const mat = new THREE.MeshStandardMaterial({ map, vertexColors: true, roughness: 0.96, bumpMap: map, bumpScale: 1.4 });
    // break up the tiling: blend the same texture at a much larger scale
    mat.onBeforeCompile = (s) => { s.fragmentShader = s.fragmentShader.replace('#include <map_fragment>', '#include <map_fragment>\n diffuseColor.rgb = mix(diffuseColor.rgb, diffuseColor.rgb*(texture2D(map, vMapUv*.137+.31).rgb/vec3(.36,.29,.22)), .55);'); };
    const m = new THREE.Mesh(geo, mat); m.receiveShadow = true; m.userData.own = true; m.name = 'ground'; g.add(m);
    const need = [...new Set((p.parts || []).map((x) => x[0]))]; const T = new Map(); await Promise.all(need.map(async (n) => T.set(n, await loadProp(n))));
    for (const [n, x, z, r, size] of p.parts || []) { const t = T.get(n), o = t.root.clone(); if (size) o.scale.setScalar(size / Math.max(t.size.x, t.size.y, t.size.z)); o.position.set(x, f(x, z) - 0.05, z); o.rotation.y = r; g.add(o); }
  }
  buildCyc(g) {
    const pts = [new THREE.Vector2(0.001, 0)]; for (let i = 0; i <= 12; i++) { const a = (i / 12) * Math.PI / 2; pts.push(new THREE.Vector2(11 + Math.sin(a) * 4, 4 - Math.cos(a) * 4)); } pts.push(new THREE.Vector2(15, 9));
    const m = new THREE.Mesh(new THREE.LatheGeometry(pts, 96), new THREE.MeshStandardMaterial({ color: 0x8d9096, roughness: 0.82, side: THREE.DoubleSide })); m.receiveShadow = true; m.userData.own = true; m.name = 'cyc'; g.add(m);
    const grid = new THREE.PolarGridHelper(6, 8, 6, 96, 0x50545c, 0x60646c); grid.position.y = 0.003; grid.material.transparent = true; grid.material.opacity = 0.25; grid.name = 'helper'; g.add(grid);
  }

  /** Reads the walkable height of the whole place from the GPU once: exact, and instant to query. */
  scanHeight(g, floor) {
    const b = new THREE.Box3().setFromObject(g), r = this.renderer, top = floor + 1.25, lo = Math.min(floor - 1.5, top - 2); const W = b.max.x - b.min.x, D = b.max.z - b.min.z, k = Math.min(2048 / Math.max(W, D), 50), w = Math.ceil(W * k), h = Math.ceil(D * k);
    const cam = new THREE.OrthographicCamera(-W / 2, W / 2, D / 2, -D / 2, 0, top - lo); cam.position.set((b.min.x + b.max.x) / 2, top, (b.min.z + b.max.z) / 2); cam.up.set(0, 0, -1); cam.lookAt(cam.position.x, lo, cam.position.z);
    const mat = new THREE.ShaderMaterial({ side: THREE.DoubleSide, vertexShader: '#include <common>\n#include <skinning_pars_vertex>\nvarying float vD; void main(){\n#include <begin_vertex>\n#include <project_vertex>\nvD = gl_Position.z*.5+.5; }', fragmentShader: 'varying float vD; void main(){ float d=clamp(vD,0.,.99999); vec3 e=fract(d*vec3(1.,255.,65025.)); e-=e.yzz*vec3(1./255.,1./255.,0.); gl_FragColor=vec4(e,1.); }' });
    const rt = new THREE.WebGLRenderTarget(w, h, { minFilter: THREE.NearestFilter, magFilter: THREE.NearestFilter }); const s = new THREE.Scene(); s.overrideMaterial = mat; const parent = g.parent; s.add(g); const vis = []; g.traverse((o) => { if (o.isMesh && [o.material].flat().some((m) => m.transparent)) { vis.push(o); o.visible = false; } });
    r.setRenderTarget(rt); r.setClearColor(0, 0); r.clear(); r.render(s, cam); const px = new Uint8Array(w * h * 4); r.readRenderTargetPixels(rt, 0, 0, w, h, px); r.setRenderTarget(null); vis.forEach((o) => (o.visible = true)); if (parent) parent.add(g); else s.remove(g); rt.dispose(); mat.dispose();
    const H = new Float32Array(w * h); for (let i = 0; i < w * h; i++) H[i] = px[i * 4 + 3] ? top - (px[i * 4] / 255 + px[i * 4 + 1] / 65025 + px[i * 4 + 2] / 16581375) * (top - lo) : NaN;
    const at = (i, j) => (i < 0 || j < 0 || i >= w || j >= h ? NaN : H[(h - 1 - j) * w + i]);
    return (x, z) => { const u = (x - b.min.x) * k - 0.5, v = (z - b.min.z) * k - 0.5, i = Math.floor(u), j = Math.floor(v), a = u - i, c = v - j; const q = [at(i, j), at(i + 1, j), at(i, j + 1), at(i + 1, j + 1)]; const o = q.filter((e) => e === e); if (!o.length) return null; const m = Math.min(...o); if (o.length < 4 || Math.max(...o) - m > 0.12) return m; return (q[0] * (1 - a) + q[1] * a) * (1 - c) + (q[2] * (1 - a) + q[3] * a) * c; };
  }
  ground = (x, z) => { if (!this.height) return this.floor; const h = this.height(x, z); return h == null || h > this.floor + (this.place.kind === 'mesh' ? 0.55 : 1e9) ? this.floor : h; };

  // ---------------------------------------------------------------- light
  async applyLight(L) {
    this.lightData = L = { ...defaultLight(), ...L }; const p = this.place; const id = L.sky && HDRIS[L.sky] ? L.sky : p.hdri, H = HDRIS[id], file = H.from || id;
    const sky = await loadHDRI(file); if (this.place !== p || this.lightData !== L) return; let env = this.envs.get(file); if (!env) { env = this.pm.fromEquirectangular(sky.tex).texture; this.envs.set(file, env); }
    const S = this.scene; S.environment = env; this.skyId = id;
    if (p.kind === 'dome') { if (!this.dome || this.dome.userData.id !== file) { this.dome?.removeFromParent(); this.dome = new GroundedSkybox(sky.tex, p.h, p.r, 96); this.dome.position.y = p.h; this.dome.userData.id = file; this.dome.name = 'dome'; this.set.add(this.dome); if (!this.catcher) { this.catcher = new THREE.Mesh(new THREE.CircleGeometry(1, 48).rotateX(-Math.PI / 2), new THREE.ShadowMaterial({ opacity: 0.55 })); this.catcher.receiveShadow = true; this.catcher.position.y = 0.004; } this.catcher.scale.setScalar(p.r * 0.95); this.set.add(this.catcher); } S.background = null; }
    else if (p.kind === 'stage') S.background = new THREE.Color(0x24262b); else S.background = sky.tex;
    const dim = 1 - (L.dark || 0) * 0.92; S.backgroundIntensity = (H.bg ?? 1) * L.env * dim; if (this.dome) this.dome.material.color.setScalar((H.bg ?? 1) * L.env * dim);
    S.environmentIntensity = (H.env ?? 1) * L.env * (p.envInt ?? (p.indoor ? 0.55 : 0.9)) * dim;
    const c = H.sun || [1.4, 1.4, 1.4], m = Math.max(...c); const o = p.sun; const base0 = new THREE.Vector3(...(H.sunDir || [0.45, 0.8, 0.4])).normalize(); const az = (L.az ?? o?.az ?? Math.atan2(base0.x, base0.z) / DEG) * DEG, el = (L.el ?? o?.el ?? Math.asin(base0.y) / DEG) * DEG; this.sunAngles = [az / DEG, el / DEG];
    this.sunDir = new THREE.Vector3(Math.sin(az) * Math.cos(el), Math.sin(el), Math.cos(az) * Math.cos(el)); S.backgroundRotation.set(0, 0, 0); if (L.az != null && p.kind !== 'dome') { const d = az - Math.atan2(base0.x, base0.z); S.backgroundRotation.y = d; } S.environmentRotation.copy(S.backgroundRotation);
    const w = L.warm || 0; this.sun.color.setRGB((c[0] / m) * (1 + 0.25 * w), c[1] / m, (c[2] / m) * (1 - 0.45 * w)); this.sun.intensity = Math.max(0.0, Math.min(m, 6)) * L.sun * (p.indoor && !o ? 0.6 : 1) * (1 - (L.dark || 0) * 0.9); this.bounce.intensity = (p.kind === 'stage' ? 0.15 : p.indoor ? 0.35 : 0.75) * L.env * (H.env ?? 1) * dim * (p.bounce ?? 1); this.lampK = L.lamps ?? 1; for (const l of this.lamps) l.intensity = l.userData.i * this.lampK;
    const open = p.kind === 'village'; const hz = this.horizon(sky.tex, file); const fk = Math.max(L.fog || 0, open ? 0.05 : 0); S.fog = fk > 0 && p.kind !== 'dome' ? new THREE.FogExp2(new THREE.Color(...hz).multiplyScalar(S.backgroundIntensity), open ? 0.0009 + fk * 0.028 : fk * 0.05) : null; if (p.kind === 'stage' && S.fog) S.fog.color.set(0x9aa0a8);
    this.grade = { ...LOOKS[L.look] || LOOKS.cinema }; this.exposure = L.exposure * (p.exp ?? (p.kind === 'stage' ? 1.05 : p.indoor ? 1.35 : 1.45)); this.needShadow = true;
  }
  horizon(tex, id) { this.hz ||= new Map(); if (this.hz.has(id)) return this.hz.get(id); const { data, width: W, height: H } = tex.image, f = THREE.DataUtils.fromHalfFloat, c = [0, 0, 0]; let n = 0; for (let y = Math.floor(H * 0.505); y < H * 0.53; y += 4) for (let x = 0; x < W; x += 16) { const i = (y * W + x) * 4; for (let k = 0; k < 3; k++) c[k] += Math.min(4, f(data[i + k])); n++; } const o = c.map((v) => v / n); this.hz.set(id, o); return o; }

  /** Keeps shadow detail where the camera looks. */
  aimSun(at, r = 14) { const s = this.sun, R = r; this.shadowR = R; const c = s.shadow.camera; if (c.right !== R) { c.left = c.bottom = -R; c.right = c.top = R; c.near = 1; c.far = 130; c.updateProjectionMatrix(); } const texel = (2 * R) / s.shadow.mapSize.x; const q = new THREE.Quaternion().setFromUnitVectors(new THREE.Vector3(0, 0, 1), this.sunDir || new THREE.Vector3(0, 1, 0)); const l = at.clone().applyQuaternion(q.clone().invert()); l.x = Math.round(l.x / texel) * texel; l.y = Math.round(l.y / texel) * texel; const p = l.applyQuaternion(q); s.target.position.copy(p); s.position.copy(p).addScaledVector(this.sunDir || new THREE.Vector3(0, 1, 0), 65); s.target.updateMatrixWorld(); s.updateMatrixWorld(); }

  // ---------------------------------------------------------------- drawing
  draw(o = {}) {
    const Q = QUALITY[o.quality || this.quality]; this.post.size(this.W, this.H, Q.msaa); this.renderer.setRenderTarget(this.post.main); this.renderer.setClearColor(0, 1); this.renderer.render(this.scene, this.camera);
  }
  finish(o = {}) {
    const Q = QUALITY[o.quality || this.quality]; this.post.finish(this.camera, { grade: o.grade || this.grade || LOOKS.cinema, exposure: (o.exposure || 1) * (this.exposure || 1), dof: Q.dof ? o.dof : null, taps: Q.dof, bloom: Q.bloom, lens: o.lens || 35, seed: o.seed, fade: o.fade, fadeWhite: o.fadeWhite, blurred: o.blurred, grain: o.grain });
  }

  /** Pulls a camera point in front of whatever wall stands between it and its subject. */
  clearView(t, p) {
    const d = p.clone().sub(t), L = d.length(); if (L < 0.2) return p; d.divideScalar(L); const r = this.ray ||= new THREE.Raycaster(); r.near = 0.25; r.far = L + 0.3; r.set(t, d); r.camera = this.camera; let best = L + 0.3; for (const h of r.intersectObject(this.set, true)) if (!/dome|helper|cyc/.test(h.object.name) && ![h.object.material].flat()[0].transparent) { best = h.distance; break; }
    return best < L + 0.25 ? t.clone().addScaledVector(d, Math.max(0.3, best - 0.25)) : p;
  }

  /** Triangles of the place near a point, for physics. */
  collectTriangles(c, R, props = []) {
    const pos = []; const v = [new THREE.Vector3(), new THREE.Vector3(), new THREE.Vector3()], box = new THREE.Box3(new THREE.Vector3(c.x - R, c.y - 3, c.z - R), new THREE.Vector3(c.x + R, c.y + 4, c.z + R)), t = new THREE.Box3(), mb = new THREE.Box3();
    for (const root of [this.set, ...props]) root.traverse((o) => {
      if (!o.isMesh || /dome|helper|cyc/.test(o.name)) return; if (!o.geometry.boundingBox) o.geometry.computeBoundingBox(); mb.copy(o.geometry.boundingBox).applyMatrix4(o.matrixWorld); if (!mb.intersectsBox(box)) return; if ([o.material].flat()[0].transparent) return;
      const P = o.geometry.attributes.position, I = o.geometry.index, n = I ? I.count : P.count; for (let i = 0; i < n; i += 3) { t.makeEmpty(); for (let k = 0; k < 3; k++) { v[k].fromBufferAttribute(P, I ? I.getX(i + k) : i + k).applyMatrix4(o.matrixWorld); t.expandByPoint(v[k]); } if (t.intersectsBox(box)) for (const q of v) pos.push(q.x, q.y, q.z); if (pos.length > 9 * 90000) return; }
    });
    return new Float32Array(pos);
  }
}
