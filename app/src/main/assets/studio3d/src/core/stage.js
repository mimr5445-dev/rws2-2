// stage.js — WebGL stage: renderer, camera, lighting presets, HDRI environments, fog, ground
import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { TransformControls } from 'three/addons/controls/TransformControls.js';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';

export const LIGHT_PRESETS = {
  studio: {
    label: 'استوديو',
    env: null, envIntensity: 1.0, exposure: 1.05,
    hemi: { sky: 0xbfd4ff, ground: 0x2a2418, intensity: 0.55 },
    key: { color: 0xfff2dd, intensity: 2.1, pos: [5, 8, 6] },
    fill: { color: 0x9db7ff, intensity: 0.7, pos: [-6, 4, -4] },
    rim: { color: 0xffd9a0, intensity: 1.1, pos: [-3, 5, -7] },
    fog: { color: 0x0a0c10, near: 30, far: 160 },
    bg: 0x0d1118,
  },
  day: {
    label: 'نهار مشمس',
    env: 'hdri-esplanade', envIntensity: 1.0, exposure: 1.0,
    hemi: { sky: 0xbfe3ff, ground: 0x8a7a5c, intensity: 0.7 },
    key: { color: 0xfff6e6, intensity: 3.2, pos: [8, 14, 6] },
    fill: { color: 0xcfe6ff, intensity: 0.8, pos: [-8, 6, -6] },
    rim: { color: 0xffffff, intensity: 0.5, pos: [0, 6, -10] },
    fog: { color: 0xcfe3f2, near: 60, far: 320 },
    bg: 0x9ec6e8,
  },
  sunset: {
    label: 'غروب سينمائي',
    env: 'hdri-venice', envIntensity: 1.1, exposure: 1.1,
    hemi: { sky: 0xffb27a, ground: 0x2c1c12, intensity: 0.5 },
    key: { color: 0xff9944, intensity: 3.0, pos: [-10, 4, 8] },
    fill: { color: 0x5f7fff, intensity: 0.6, pos: [8, 5, -6] },
    rim: { color: 0xffd0a0, intensity: 1.4, pos: [-4, 3, -10] },
    fog: { color: 0xd9884f, near: 25, far: 200 },
    bg: 0xe08850,
  },
  night: {
    label: 'ليل قمري',
    env: 'hdri-moonless', envIntensity: 0.85, exposure: 1.15,
    hemi: { sky: 0x27354f, ground: 0x0b0e14, intensity: 0.35 },
    key: { color: 0x9db8ff, intensity: 1.5, pos: [-6, 12, -8] },
    fill: { color: 0x334466, intensity: 0.5, pos: [6, 4, 6] },
    rim: { color: 0x6688cc, intensity: 0.8, pos: [0, 3, 10] },
    fog: { color: 0x0a1220, near: 20, far: 140 },
    bg: 0x080d18,
  },
  noir: {
    label: 'نوار',
    env: null, envIntensity: 0.35, exposure: 1.1,
    hemi: { sky: 0x222222, ground: 0x050505, intensity: 0.18 },
    key: { color: 0xffffff, intensity: 3.6, pos: [4, 9, 3] },
    fill: { color: 0x000000, intensity: 0.0, pos: [-6, 3, -4] },
    rim: { color: 0xaab4c8, intensity: 1.2, pos: [-5, 6, -8] },
    fog: { color: 0x000000, near: 12, far: 90 },
    bg: 0x000000,
  },
};

export class Stage {
  constructor(canvas, assets) {
    this.canvas = canvas;
    this.assets = assets;

    this.renderer = new THREE.WebGLRenderer({
      canvas,
      antialias: false, // استقرار أعلى على الموبايل (MSAA يسبب انهيارات GPU)
      alpha: false,
      preserveDrawingBuffer: false, // استقرار أعلى؛ التقط الصور بعد الرسم مباشرة
      powerPreference: 'high-performance',
    });
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure = 1.05;
    this.renderer.shadowMap.enabled = true;
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;

    this.scene = new THREE.Scene();
    this.camera = new THREE.PerspectiveCamera(45, 1, 0.05, 2000);
    this.camera.position.set(3.2, 2.2, 4.6);

    this.orbit = new OrbitControls(this.camera, canvas);
    this.orbit.enableDamping = true;
    this.orbit.dampingFactor = 0.07;
    this.orbit.target.set(0, 1, 0);
    this.orbit.maxPolarAngle = Math.PI * 0.495;

    this.transform = new TransformControls(this.camera, canvas);
    this.transform.addEventListener('dragging-changed', (e) => {
      this.orbit.enabled = !e.value;
    });
    this.transform.setSize(0.82);
    this.scene.add(this.transform.getHelper ? this.transform.getHelper() : this.transform);

    // lights
    this.hemi = new THREE.HemisphereLight(0xbfd4ff, 0x2a2418, 0.55);
    this.scene.add(this.hemi);
    this.key = new THREE.DirectionalLight(0xfff2dd, 2.1);
    this.key.position.set(5, 8, 6);
    this.key.castShadow = true;
    this.key.shadow.mapSize.set(1024, 1024);
    this.key.shadow.camera.near = 0.5;
    this.key.shadow.camera.far = 80;
    const s = 14;
    this.key.shadow.camera.left = -s;
    this.key.shadow.camera.right = s;
    this.key.shadow.camera.top = s;
    this.key.shadow.camera.bottom = -s;
    this.key.shadow.bias = -0.0004;
    this.scene.add(this.key);
    this.fill = new THREE.DirectionalLight(0x9db7ff, 0.7);
    this.fill.position.set(-6, 4, -4);
    this.scene.add(this.fill);
    this.rim = new THREE.DirectionalLight(0xffd9a0, 1.1);
    this.rim.position.set(-3, 5, -7);
    this.scene.add(this.rim);

    // ground
    this.ground = new THREE.Mesh(
      new THREE.CircleGeometry(60, 64).rotateX(-Math.PI / 2),
      new THREE.MeshStandardMaterial({ color: 0x141a24, roughness: 0.92, metalness: 0.04 }),
    );
    this.ground.receiveShadow = true;
    this.ground.position.y = -0.001;
    this.scene.add(this.ground);

    this.grid = new THREE.GridHelper(60, 60, 0x2c384c, 0x1a2230);
    this.grid.position.y = 0.002;
    this.scene.add(this.grid);

    // default environment (room) — replaced when HDRI loads
    const pmrem = new THREE.PMREMGenerator(this.renderer);
    this.scene.environment = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;
    this.scene.background = new THREE.Color(0x0d1118);

    this.currentPreset = 'studio';
    this.applyPreset('studio');

    this._onResize = () => this.resize();
    window.addEventListener('resize', this._onResize);
    this.resize();
  }

  resize() {
    const wrap = this.canvas.parentElement;
    const w = Math.max(wrap.clientWidth, 2);
    const h = Math.max(wrap.clientHeight, 2);
    this.renderer.setSize(w, h, false);
    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
  }

  async applyPreset(name, hdriOverride = undefined) {
    const p = LIGHT_PRESETS[name] || LIGHT_PRESETS.studio;
    this.currentPreset = name;
    this.hemi.color.setHex(p.hemi.sky);
    this.hemi.groundColor.setHex(p.hemi.ground);
    this.hemi.intensity = p.hemi.intensity;
    this.key.color.setHex(p.key.color);
    this.key.intensity = p.key.intensity;
    this.key.position.set(...p.key.pos);
    this.fill.color.setHex(p.fill.color);
    this.fill.intensity = p.fill.intensity;
    this.fill.position.set(...p.fill.pos);
    this.rim.color.setHex(p.rim.color);
    this.rim.intensity = p.rim.intensity;
    this.rim.position.set(...p.rim.pos);
    this.scene.fog = new THREE.Fog(p.fog.color, p.fog.near, p.fog.far);
    this.scene.background = new THREE.Color(p.bg);
    this.renderer.toneMappingExposure = p.exposure;

    // environment HDRI
    try {
      const envId = hdriOverride !== undefined ? hdriOverride : p.env;
      const file = envId ? this.hdriFileMap?.[envId] : null;
      if (file) {
        const env = await this.assets.loadHdri(file);
        this.scene.environment = env;
      } else {
        this.scene.environment = this._roomEnv();
      }
      this.scene.environmentIntensity = p.envIntensity;
    } catch (e) {
      console.warn('HDRI load failed', e);
    }
    if (this.onPresetApplied) this.onPresetApplied(name);
  }

  _roomEnv() {
    if (!this._room) {
      const pmrem = new THREE.PMREMGenerator(this.renderer);
      this._room = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;
    }
    return this._room;
  }

  setFogAmount(v) {
    const p = LIGHT_PRESETS[this.currentPreset] || LIGHT_PRESETS.studio;
    if (v <= 0.001) {
      this.scene.fog = null;
      return;
    }
    const near = THREE.MathUtils.lerp(p.fog.near, p.fog.near * 0.15, v);
    const far = THREE.MathUtils.lerp(p.fog.far, p.fog.far * 0.22, v);
    this.scene.fog = new THREE.Fog(p.fog.color, near, far);
  }

  setExposure(v) {
    this.renderer.toneMappingExposure = v;
  }

  setGrid(show) {
    this.grid.visible = show;
    this.ground.visible = true;
  }

  frameObject(object, padding = 1.4) {
    const box = new THREE.Box3().setFromObject(object);
    if (box.isEmpty()) return;
    const size = box.getSize(new THREE.Vector3());
    const center = box.getCenter(new THREE.Vector3());
    const maxDim = Math.max(size.x, size.y, size.z);
    const dist = (maxDim / (2 * Math.tan((this.camera.fov * Math.PI) / 360))) * padding;
    const dir = new THREE.Vector3(0.8, 0.55, 1).normalize();
    this.camera.position.copy(center).addScaledVector(dir, dist);
    this.orbit.target.copy(center);
    this.orbit.update();
    // extend shadow camera for large scenes
    if (maxDim > 12) {
      const s = maxDim * 1.2;
      this.key.shadow.camera.left = -s;
      this.key.shadow.camera.right = s;
      this.key.shadow.camera.top = s;
      this.key.shadow.camera.bottom = -s;
      this.key.shadow.camera.far = Math.max(80, dist * 3);
      this.key.shadow.camera.updateProjectionMatrix();
    }
  }

  render() {
    this.orbit.update();
    this.renderer.render(this.scene, this.camera);
  }
}
