// main.js — Rakan Studio 3D orchestrator
import * as THREE from 'three';
import { AssetManager } from './core/assets.js';
import { Actor } from './core/actor.js';
import { PhysicsWorld } from './core/physics.js';
import { IKManager, TwoBoneIK } from './core/ik.js';
import { FilmTimeline, Shot, downloadBlob } from './core/timeline.js';
import { Stage } from './core/stage.js';
import { createUI } from './ui/ui.js';

class StudioApp {
  constructor() {
    this.canvas = document.getElementById('viewport');
    this.assets = new AssetManager(null); // renderer patched in init()
    this.actors = [];
    this.importedAssets = [];
    this.selected = null;
    this.selectedBone = null;
    this.selectedCamKey = -1;
    this.mode = 'library';
    this.bonePicking = false;
    this.transformMode = 'translate';
  }

  async init() {
    await this.assets.initSkeletonUtils();
    this.stage = new Stage(this.canvas, this.assets);
    this.assets.renderer = this.stage.renderer;
    this.assets.pmrem = new THREE.PMREMGenerator(this.stage.renderer);
    this.assets.ktx2.detectSupport(this.stage.renderer);

    this.physics = new PhysicsWorld();
    this.ik = new IKManager(this.stage.scene);
    this.film = new FilmTimeline(this.stage.camera);
    this.film.onCue = (cue) => {
      const actor = this.actors.find((a) => a.id === cue.actorId);
      if (actor) actor.play(cue.clip, { fade: cue.fade ?? 0.3, speed: cue.speed ?? 1, loop: cue.loop !== false });
    };

    this.manifest = await this.assets.loadManifest();
    // HDRI id → file map for the stage
    const hdriMap = {};
    for (const pack of this.manifest.packs) {
      for (const item of pack.items) {
        if (item.kind === 'hdri') hdriMap[item.id] = item.file;
      }
    }
    this.stage.hdriFileMap = hdriMap;

    this.ui = createUI(this);
    this.ui.refresh();
    this.bindViewportPicking();
    this.bindKeyboard();
    this.bindDragDrop();

    this.clock = new THREE.Clock();
    this.fps = 60;
    this._fpsAcc = 0;
    this._fpsCount = 0;
    this._fpsTimer = 0;
    this.recStart = 0;
    this.rendererLoop();
  }

  /* ================= scene building ================= */

  async addAssetToScene(asset) {
    this.ui.setLoading(true, `جارٍ تحميل: ${asset.name}…`, 0.1);
    try {
      const model = await this.assets.loadModel(asset.file, (f) => this.ui.setLoading(true, `جارٍ تحميل: ${asset.name}…`, f));
      const actor = new Actor(model.scene, model.animations, {
        id: `${asset.id}-${Math.random().toString(36).slice(2, 6)}`,
        name: asset.name,
        kind: asset.kind,
      });
      actor.assetRef = asset.id;
      actor.assetFile = asset.file;

      // auto-scale characters to their real-world height hint
      if (asset.kind === 'character') {
        const box = new THREE.Box3().setFromObject(actor.root);
        const h = Math.max(box.max.y - box.min.y, 1e-3);
        const want = asset.height || 1.8;
        const k = want / h;
        if (k > 0.01 && k < 100 && Math.abs(k - 1) > 0.05) actor.root.scale.setScalar(k);
        actor.root.position.y = -box.min.y * k;
      }

      this.stage.scene.add(actor.root);
      this.actors.push(actor);

      // default animation
      const def = asset.defaultClip && actor.getClipNames().includes(asset.defaultClip)
        ? asset.defaultClip
        : actor.getClipNames()[0];
      if (def) actor.play(def, { fade: 0 });

      this.selectActor(actor);
      if (asset.kind === 'place' || asset.kind === 'vehicle') {
        this.stage.frameObject(actor.root);
      }
      this.ui.refresh();
      this.ui.setStatus(`✅ تمت إضافة: ${asset.name}`);
    } catch (err) {
      console.error(err);
      this.ui.setStatus(`❌ فشل تحميل ${asset.name}: ${err.message || err}`);
    } finally {
      this.ui.setLoading(false);
    }
  }

  removeActor(actor) {
    this.stage.scene.remove(actor.root);
    this.ik.removeActor(actor);
    this.physics.removeChainsOf(actor);
    if (this.physics.ragdolls.has(actor)) this.physics.toggleRagdoll(actor);
    actor.dispose();
    this.actors = this.actors.filter((a) => a !== actor);
    if (this.selected === actor) {
      this.selected = null;
      this.detachTransform();
    }
    this.ui.refresh();
  }

  selectActor(actor) {
    this.selected = actor;
    this.selectedBone = null;
    this.ui.setSelectedLabel(actor ? actor.name : 'لا يوجد تحديد');
    this.ui.renderActors();
    this.ui.renderClips();
    this.ui.renderBoneTree();
    this.ui.renderIKChains();
    this.ui.renderMorphs();
    this.ui.showBoneDetail(null);
    if (actor) {
      this.stage.transform.attach(actor.root);
      this.stage.transform.setMode(this.transformMode);
    } else this.detachTransform();
  }

  selectBone(bone) {
    this.selectedBone = bone;
    this.ui.showBoneDetail(bone);
    if (bone) {
      this.stage.transform.attach(bone);
      this.stage.transform.setMode('rotate');
    }
    if (this.bonePicking && bone) {
      this.bonePicking = false;
      document.getElementById('btn-bones-pick').classList.remove('primary');
      document.getElementById('btn-bones-pick').classList.add('ghost');
    }
  }

  setTransformMode(mode) {
    this.transformMode = mode;
    this.stage.transform.setMode(mode);
    if (!this.stage.transform.object && this.selected) {
      this.stage.transform.attach(this.selected.root);
    }
  }

  detachTransform() {
    this.stage.transform.detach();
    this.stage.transform.object = null;
  }

  frameSelection() {
    const obj = this.selectedBone || this.selected?.root;
    if (obj) this.stage.frameObject(obj, 1.9);
  }

  toggleSkeletonAll() {
    const anyOn = this.actors.some((a) => a.skeletonHelpers.length);
    for (const a of this.actors) a.toggleSkeleton(!anyOn);
    return !anyOn;
  }

  /* ================= animation / lab ================= */

  togglePlay() {
    if (this.mode === 'direct') {
      if (this.film.playing) this.film.pause();
      else this.film.play();
    } else {
      const a = this.selected;
      if (!a) return;
      a.pause(a.mixer.timeScale !== 0);
    }
  }

  stopPlay() {
    this.film.stop();
    this.ui.updatePlayhead();
    this.ui.showCaption(null);
  }

  playFilm() {
    this.film.play();
    this.ui.setStatus('🎬 جارٍ تشغيل الفيلم…');
  }

  toggleAnimPause() {
    const a = this.selected;
    if (!a) return;
    a.pause(a.mixer.timeScale !== 0);
  }

  resetPose() {
    const a = this.selected;
    if (!a) return;
    a.restorePose();
    this.ui.refresh();
    this.ui.setStatus('🧍 تمت استعادة الوضعية الأصلية');
  }

  enableIK(id) {
    const actor = this.selected;
    if (!actor) return;
    let chainDef;
    if (id === 'custom') {
      // build a 3-bone chain downward from the selected bone
      const start = this.selectedBone || actor.bones[0];
      const mid = start.children.find((c) => c.isBone);
      const end = mid?.children.find((c) => c.isBone);
      if (!mid || !end) {
        this.ui.setStatus('⚠️ اختر عظمة لها ثلاثة أبناء متتالية لسلسلة مخصصة');
        return;
      }
      chainDef = { id: 'custom', label: 'سلسلة مخصصة', root: start.name, mid: mid.name, end: end.name };
    } else {
      chainDef = actor.chainHints.find((c) => c.id === id);
    }
    if (!chainDef) return;
    const ik = this.ik.addChain(actor, chainDef);
    ik.strength = parseFloat(document.getElementById('ik-strength').value);
    ik.captureTarget();
    this.selectBone(null);
    this.stage.transform.attach(ik.gizmo);
    this.stage.transform.setMode('translate');
    this.ui.setStatus(`🧲 IK مفعّل: ${chainDef.label} — اسحب الكرة الذهبية`);
    this.ui.refresh();
  }

  addSpringFromSelection() {
    const actor = this.selected;
    const bone = this.selectedBone;
    if (!actor || !bone) {
      this.ui.setStatus('⚠️ حدّد عظمة أولاً (من الشجرة العظمية) لتبدأ منها السلسلة المرنة');
      return;
    }
    // chain = selected bone + single-child descendants (max 6)
    const names = [bone.name];
    let cur = bone;
    for (let i = 0; i < 6; i++) {
      const kids = cur.children.filter((c) => c.isBone);
      if (!kids.length) break;
      cur = kids[0];
      names.push(cur.name);
    }
    if (names.length < 2) {
      this.ui.setStatus('⚠️ العظمة المحددة ليست بداية سلسلة (لا أبناء)');
      return;
    }
    this.physics.addSpringChain(actor, names);
    this.ui.renderSprings();
    this.ui.setStatus(`🌊 تمت إضافة سلسلة مرنة (${names.length} عظام)`);
  }

  removeSpring(chain) {
    this.physics.chains = this.physics.chains.filter((c) => c.chain !== chain);
    for (const a of this.actors) {
      a.springChains = a.springChains.filter((s) => s.chain !== chain);
    }
    this.ui.renderSprings();
  }

  clearSprings() {
    this.physics.clearChains();
    this.ui.renderSprings();
  }

  toggleRagdoll() {
    const actor = this.selected;
    if (!actor) return false;
    return this.physics.toggleRagdoll(actor);
  }

  /* ================= recording / export ================= */

  async toggleRecording() {
    if (this.film.recording) {
      this.ui.setLoading(true, 'جارٍ تجهيز الفيديو…', 0.6);
      const blob = await this.film.stopRecording();
      this.ui.setLoading(false);
      if (blob) {
        downloadBlob(blob, `rakan-film-${Date.now()}.webm`);
        this.ui.setStatus('💾 تم حفظ الفيلم (WebM)');
      }
      this.ui.setRec(false);
    } else {
      await this.film.startRecording(this.canvas, 30);
      this.recStart = performance.now();
      this.ui.setRec(true);
      this.ui.setStatus('⏺ التسجيل جارٍ — شغّل الفيلم الآن');
    }
  }

  capturePNG() {
    // preserveDrawingBuffer معطّل للاستقرار — نرسم إطاراً ثم نلتقط فوراً
    this.stage.render();
    this.canvas.toBlob((blob) => {
      if (blob) {
        downloadBlob(blob, `rakan-frame-${Date.now()}.png`);
        this.ui.setStatus('📷 تم حفظ اللقطة');
      }
    }, 'image/png');
  }

  saveProject() {
    const info = this.actors.map((a) => ({
      name: a.name,
      assetFile: a.assetFile,
      assetRef: a.assetRef,
      position: a.root.position.toArray(),
      rotation: a.root.rotation.toArray().slice(0, 3),
      scale: a.root.scale.toArray(),
      clip: a.currentClip,
      rootMotion: a.rootMotion,
    }));
    const data = this.film.serializeProject(info);
    const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
    downloadBlob(blob, `rakan-project-${Date.now()}.json`);
    this.ui.setStatus('💾 تم حفظ المشروع');
  }

  async loadProjectFile(file) {
    try {
      const text = await file.text();
      const data = JSON.parse(text);
      const actorInfo = this.film.loadProject(data);
      this.ui.refresh();
      // rebuild actors
      for (const info of actorInfo) {
        const asset = this.#findAsset(info.assetRef) || { id: info.assetRef, name: info.name, file: info.assetFile, kind: 'character' };
        await this.addAssetToScene(asset);
        const a = this.actors[this.actors.length - 1];
        if (a) {
          a.root.position.fromArray(info.position);
          a.root.rotation.set(...info.rotation);
          a.root.scale.fromArray(info.scale);
          if (info.clip) a.play(info.clip, { fade: 0 });
          a.rootMotion = !!info.rootMotion;
        }
      }
      this.ui.refresh();
      this.ui.setStatus('📂 تم فتح المشروع');
    } catch (err) {
      this.ui.setStatus(`❌ فشل فتح المشروع: ${err.message}`);
    }
  }

  #findAsset(ref) {
    for (const pack of this.manifest.packs) {
      for (const item of pack.items) if (item.id === ref) return item;
    }
    return this.importedAssets.find((a) => a.id === ref);
  }

  /* ================= import ================= */

  async importFiles(files) {
    for (const file of files) {
      this.ui.setLoading(true, `جارٍ استيراد: ${file.name}…`, 0.2);
      try {
        const url = URL.createObjectURL(file);
        await this.#importFromUrl(url, file.name);
      } catch (err) {
        this.ui.setStatus(`❌ فشل استيراد ${file.name}: ${err.message || err}`);
      }
    }
    this.ui.setLoading(false);
    this.ui.refresh();
  }

  async importUrl(url) {
    this.ui.setLoading(true, 'جارٍ التحميل من الرابط…', 0.2);
    try {
      // convenience: GitHub blob links → raw links
      let u = url.trim();
      const gh = u.match(/^https?:\/\/github\.com\/([^/]+)\/([^/]+)\/blob\/(.+)$/);
      if (gh) u = `https://raw.githubusercontent.com/${gh[1]}/${gh[2]}/${gh[3]}`;
      await this.#importFromUrl(u, u.split('/').pop() || 'imported.glb');
    } catch (err) {
      this.ui.setStatus(`❌ فشل التحميل: ${err.message || err}`);
    }
    this.ui.setLoading(false);
    this.ui.refresh();
  }

  async #importFromUrl(url, filename) {
    const model = await this.assets.loadModel(url);
    const actor = new Actor(model.scene, model.animations, {
      id: `import-${Math.random().toString(36).slice(2, 8)}`,
      name: filename.replace(/\.[^.]+$/, ''),
      kind: 'character',
    });
    // fit scale if wildly off
    const box = new THREE.Box3().setFromObject(actor.root);
    const h = Math.max(box.max.y - box.min.y, 1e-3);
    if (h > 12 || h < 0.3) {
      const k = 1.8 / h;
      actor.root.scale.setScalar(k);
    }
    this.stage.scene.add(actor.root);
    this.actors.push(actor);
    const def = actor.getClipNames()[0];
    if (def) actor.play(def, { fade: 0 });
    this.importedAssets.push({
      id: actor.id,
      name: actor.name,
      file: url,
      kind: 'character',
      joints: actor.bones.length,
      clips: actor.getClipNames(),
      morphs: [...actor.morphs.keys()],
      credit: 'مستورد بواسطة المستخدم',
      license: 'حسب مصدر الملف',
    });
    this.selectActor(actor);
    this.stage.frameObject(actor.root);
    this.ui.setStatus(`✅ تم استيراد: ${filename} (${actor.bones.length} عظمة، ${actor.getClipNames().length} حركة)`);
  }

  bindDragDrop() {
    const wrap = document.getElementById('viewport-wrap');
    const overlay = document.getElementById('drop-overlay');
    wrap.addEventListener('dragover', (e) => {
      e.preventDefault();
      overlay.classList.remove('hidden');
    });
    wrap.addEventListener('dragleave', () => overlay.classList.add('hidden'));
    wrap.addEventListener('drop', (e) => {
      e.preventDefault();
      overlay.classList.add('hidden');
      const files = [...(e.dataTransfer?.files || [])];
      if (files.length) this.importFiles(files);
    });
  }

  /* ================= picking ================= */

  bindViewportPicking() {
    const raycaster = new THREE.Raycaster();
    const pointer = new THREE.Vector2();
    let downPos = null;

    this.canvas.addEventListener('pointerdown', (e) => {
      downPos = { x: e.clientX, y: e.clientY };
    });

    this.canvas.addEventListener('pointerup', (e) => {
      if (!downPos) return;
      const moved = Math.hypot(e.clientX - downPos.x, e.clientY - downPos.y);
      downPos = null;
      if (moved > 6) return; // was a drag (orbit / gizmo)
      if (this.stage.transform.dragging) return;

      const rect = this.canvas.getBoundingClientRect();
      pointer.x = ((e.clientX - rect.left) / rect.width) * 2 - 1;
      pointer.y = -((e.clientY - rect.top) / rect.height) * 2 + 1;
      raycaster.setFromCamera(pointer, this.camera3d());

      // IK gizmos first
      const gizmos = this.ik.pickables();
      const hitG = raycaster.intersectObjects(gizmos, true)[0];
      if (hitG) {
        const ik = this.ik.chains.find((c) => c.gizmo === hitG.object);
        if (ik) {
          this.stage.transform.attach(ik.gizmo);
          this.stage.transform.setMode('translate');
          this.ui.setStatus(`🧲 تحريك هدف IK: ${ik.chain.label}`);
          return;
        }
      }

      const meshes = [];
      for (const a of this.actors) a.root.traverse((o) => { if (o.isMesh || o.isSkinnedMesh) meshes.push(o); });
      const hit = raycaster.intersectObjects(meshes, false)[0];
      if (!hit) {
        if (this.bonePicking === false) this.selectActor(null);
        return;
      }

      if (this.bonePicking) {
        // nearest bone to the hit point
        let actor = this.#actorOf(hit.object);
        if (!actor) return;
        let best = null;
        let bestD = Infinity;
        const p = hit.point;
        for (const b of actor.bones) {
          const wp = new THREE.Vector3();
          b.getWorldPosition(wp);
          const d = wp.distanceTo(p);
          if (d < bestD) { bestD = d; best = b; }
        }
        if (best) {
          this.selected = actor;
          this.selectBone(best);
          this.ui.renderBoneTree();
          this.ui.setStatus(`🦴 تحديد عظمة: ${best.name}`);
        }
        return;
      }

      const actor = this.#actorOf(hit.object);
      if (actor) {
        this.selectActor(actor);
        this.ui.setStatus(`✅ ${actor.name}`);
      }
    });
  }

  #actorOf(obj) {
    let o = obj;
    while (o) {
      if (o.userData && o.userData.actorId) {
        return this.actors.find((a) => a.id === o.userData.actorId) || null;
      }
      o = o.parent;
    }
    // fallback: containment
    for (const a of this.actors) {
      let p = obj;
      while (p) {
        if (p === a.root) return a;
        p = p.parent;
      }
    }
    return null;
  }

  camera3d() {
    return this.stage.camera;
  }

  /* ================= keyboard ================= */

  bindKeyboard() {
    window.addEventListener('keydown', (e) => {
      if (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA' || e.target.tagName === 'SELECT') return;
      switch (e.key.toLowerCase()) {
        case 'w': this.setTransformMode('translate'); break;
        case 'e': this.setTransformMode('rotate'); break;
        case 'r': this.setTransformMode('scale'); break;
        case 'f': this.frameSelection(); break;
        case 'escape': this.detachTransform(); this.selectActor(null); break;
        case ' ':
          e.preventDefault();
          this.togglePlay();
          break;
        case 'delete':
        case 'backspace':
          if (this.selected) this.removeActor(this.selected);
          break;
        case '1': document.querySelector('[data-mode="library"]').click(); break;
        case '2': document.querySelector('[data-mode="lab"]').click(); break;
        case '3': document.querySelector('[data-mode="direct"]').click(); break;
        default: break;
      }
    });
  }

  /* ================= loop ================= */

  rendererLoop() {
    const loop = () => {
      requestAnimationFrame(loop);
      const dt = Math.min(this.clock.getDelta(), 0.05);

      for (const a of this.actors) a.update(dt);
      this.physics.update(dt);
      this.ik.update();

      if (this.film.playing) {
        const st = this.film.update(dt);
        if (st) {
          this.ui.showCaption(st.shot.caption || null);
          if (this.mode === 'direct') this.ui.updatePlayhead();
        }
        if (this.film.recording) {
          this.ui.setRec(true, (performance.now() - this.recStart) / 1000);
        }
      }

      // keep transform gizmo IK targets in sync
      for (const c of this.ik.chains) {
        if (this.stage.transform.object === c.gizmo) {
          c.target.copy(c.gizmo.position);
        }
      }

      this.stage.render();

      // fps
      this._fpsCount++;
      this._fpsTimer += dt;
      if (this._fpsTimer >= 0.5) {
        this.fps = Math.round(this._fpsCount / this._fpsTimer);
        this.ui.setFps(this.fps);
        this._fpsTimer = 0;
        this._fpsCount = 0;
      }
    };
    loop();
  }
}

const app = new StudioApp();
window.__rakanApp = app; // debug + WebView bridge
app.init().catch((err) => {
  console.error(err);
  const el = document.getElementById('loading-text');
  if (el) el.textContent = `خطأ في التهيئة: ${err.message || err}`;
});
