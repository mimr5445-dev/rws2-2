// Imports characters, objects and motions from the device.
import * as THREE from 'three';
import { h, pickFile, toast, dialog, ask, btn } from './util.js';
import { parseModel, parseCharacter } from '../assets.js';
import { Rig } from '../rig.js';
import * as db from '../db.js';

const EXT = /\.(glb|gltf|vrm|fbx|obj|stl|bvh)$/i;
/** want: 'char' | 'prop' | 'motion'. Returns { id, kind, name } or null */
export async function importModel(app, want) {
  const [f] = await pickFile(''); if (!f) return null; if (!EXT.test(f.name)) { toast('الصيغ المدعومة: glb وvrm وfbx وobj وstl وbvh', true); return null; } if (f.size > 180e6) { toast('الملف أكبر من 180 ميغابايت', true); return null; }
  app.busy('قراءة ' + f.name); try {
    const data = await f.arrayBuffer(); const id = db.uid(), name = f.name.replace(EXT, '').replace(/[_-]+/g, ' ').trim(); const bvh = /\.bvh$/i.test(f.name);
    if (want === 'motion' || bvh) { const m = await parseModel(data, f.name); if (!m.animations.length) throw new Error('لا توجد حركة داخل الملف'); const root = new THREE.Group(); root.add(m.scene); const rig = new Rig(root, { bindPose: !bvh }); if (!rig.humanoid) throw new Error('هيكل الحركة ليس لشخص: ' + rig.missing.length + ' مفاصل غير معروفة'); let n = 0; for (const [i, c] of m.animations.entries()) { if (c.duration < 0.1) continue; await db.put('motions', { id: i ? id + '_' + i : id, name: m.animations.length > 1 && c.name ? c.name.replace(/^.*\|/, '') : name, file: f.name, data, index: i, loop: false, dur: c.duration }); if (++n > 30) break; } toast(n === 1 ? 'أُضيفت الحركة إلى «حركاتي»' : `أُضيفت ${n} حركات إلى «حركاتي»`); return { id, kind: 'motion', name }; }
    const c = await parseCharacter('u:' + id, data.slice(0), f.name); const human = c.rig.humanoid; const kind = human ? 'char' : 'prop'; if (want === 'char' && !human && !(await skeletonless(c))) return null; let tris = 0; c.root.traverse((o) => { if (o.isMesh) tris += (o.geometry.index?.count || o.geometry.attributes.position.count) / 3; });
    const n = (await ask(human ? 'اسم الشخصية' : 'اسم المجسم', name, 'حفظ')) || name; let female = false; if (human) female = await new Promise((r) => { const d = dialog('أسلوب الحركة', h('p', 'اختر مجموعة المشي والحركة الأنسب لهذه الشخصية.'), [['نسائي', () => r(true)], ['رجالي', () => r(false), 'main']]); d.addEventListener('close', () => r(false)); });
    await db.put('models', { id, kind, name: n, file: f.name, data, female, thumb: thumb(app, c.root), tris: Math.round(tris), clips: c.clips.length, added: Date.now() }); navigator.storage?.persist?.(); return { id, kind, name: n };
  } catch (e) { console.error(e); toast('تعذر الاستيراد: ' + (/Failed to load buffer|Failed to fetch|\.bin/.test(e.message) ? 'الملف يعتمد على ملفات أخرى. صدّره بصيغة glb واحدة.' : e.message), true); return null; } finally { app.busy(null); }
}
const skeletonless = (c) => new Promise((r) => { const d = dialog('هيكل غير بشري', h('p', c.report.bones ? `عُثر على ${c.report.bones} عظمة لكنها لا تشكل جسم إنسان كاملا، فلن تعمل عليه حركات المشي والحوار. يمكن حفظه كعنصر مع حركاته الأصلية.` : 'هذا المجسم بلا عظام، لذلك لا يمكن تحريكه كشخصية. يمكن حفظه كعنصر في المشهد.'), [['إلغاء', () => r(false)], ['احفظه كعنصر', () => r(true), 'main']]); d.addEventListener('close', () => r(false)); });
function thumb(app, root) {
  const st = app.film.stage, s = new THREE.Scene(); s.background = new THREE.Color(0x2a2d33); s.environment = st.scene.environment; const l = new THREE.DirectionalLight(0xffffff, 2.5); l.position.set(1, 2, 2); s.add(l, new THREE.HemisphereLight(0xffffff, 0x666666, 0.8)); s.add(root); root.updateMatrixWorld(true); const b = new THREE.Box3().setFromObject(root, true), c = b.getCenter(new THREE.Vector3()), d = b.getSize(new THREE.Vector3()), R = Math.max(d.x, d.y, d.z); const cam = new THREE.PerspectiveCamera(28, 0.8, R * 0.01, R * 20); cam.position.set(c.x + R * 0.5, c.y + R * 0.15, c.z + R * 2.15); cam.lookAt(c); const W = 256, H = 320, rt = new THREE.WebGLRenderTarget(W, H, { samples: 4 }), r = st.renderer; r.setRenderTarget(rt); r.render(s, cam); const px = new Uint8Array(W * H * 4); r.readRenderTargetPixels(rt, 0, 0, W, H, px); r.setRenderTarget(null); rt.dispose(); root.removeFromParent(); const cv = document.createElement('canvas'); cv.width = W; cv.height = H; const g = cv.getContext('2d'), im = g.createImageData(W, H); for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) { const i = ((H - 1 - y) * W + x) * 4, o = (y * W + x) * 4; for (let k = 0; k < 3; k++) im.data[o + k] = 255 * Math.pow(px[i + k] / 255, 1 / 2.2); im.data[o + 3] = 255; } g.putImageData(im, 0, 0); return cv.toDataURL('image/webp', 0.8);
}
export async function removeModel(id) { await db.del('models', id); }
export { btn };
