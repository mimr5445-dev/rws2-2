// assets.js — AssetManager: GLB/GLTF/FBX/OBJ/VRM loading with DRACO + KTX2 + Meshopt
import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { FBXLoader } from 'three/addons/loaders/FBXLoader.js';
import { OBJLoader } from 'three/addons/loaders/OBJLoader.js';
import { RGBELoader } from 'three/addons/loaders/RGBELoader.js';
import { DRACOLoader } from 'three/addons/loaders/DRACOLoader.js';
import { KTX2Loader } from 'three/addons/loaders/KTX2Loader.js';
import { MeshoptDecoder } from 'three/addons/libs/meshopt_decoder.module.js';

const BASE = new URL('../../', import.meta.url).href; // studio3d root

export class AssetManager {
  constructor(renderer) {
    this.renderer = renderer;
    this.cache = new Map();

    const draco = new DRACOLoader();
    draco.setDecoderPath(`${BASE}vendor/three/examples/jsm/libs/draco/gltf/`);
    this.draco = draco;

    const ktx2 = new KTX2Loader();
    ktx2.setTranscoderPath(`${BASE}vendor/three/examples/jsm/libs/basis/`);
    if (renderer) ktx2.detectSupport(renderer);
    this.ktx2 = ktx2;

    this.gltf = new GLTFLoader();
    this.gltf.setDRACOLoader(draco);
    this.gltf.setKTX2Loader(ktx2);
    this.gltf.setMeshoptDecoder(MeshoptDecoder);

    this.fbx = new FBXLoader();
    this.obj = new OBJLoader();
    this.rgbe = new RGBELoader();
    this.pmrem = renderer ? new THREE.PMREMGenerator(renderer) : null;
  }

  url(rel) {
    return rel.startsWith('http') || rel.startsWith('blob:') ? rel : `${BASE}${rel}`;
  }

  /** Load a 3D file → { scene, animations, userData } */
  async loadModel(rel, onProgress) {
    const key = `model:${rel}`;
    if (this.cache.has(key)) return this.cloneModel(this.cache.get(key));
    const url = this.url(rel);
    const lower = rel.toLowerCase();
    let result;
    if (lower.endsWith('.fbx')) {
      result = await this.#wrap(this.fbx, url, onProgress);
    } else if (lower.endsWith('.obj')) {
      result = await this.#wrap(this.obj, url, onProgress);
    } else {
      // glb / gltf / vrm — VRM is GLB-based; loads as standard skinned model
      result = await this.#wrap(this.gltf, url, onProgress);
    }
    this.cache.set(key, result);
    await this.initSkeletonUtils();
    return this.cloneModel(result);
  }

  #wrap(loader, url, onProgress) {
    return new Promise((resolve, reject) => {
      loader.load(
        url,
        (out) => {
          const scene = out.scene || out;
          const animations = out.animations || [];
          // Normalize materials for the PBR pipeline
          scene.traverse((o) => {
            if (o.isMesh || o.isSkinnedMesh) {
              o.castShadow = true;
              o.receiveShadow = true;
              o.frustumCulled = false;
              const mats = Array.isArray(o.material) ? o.material : [o.material];
              for (const m of mats) if (m && m.map) m.map.colorSpace = THREE.SRGBColorSpace;
            }
          });
          resolve({ scene, animations, userData: out.userData || {} });
        },
        (e) => onProgress && onProgress(e.total ? e.loaded / e.total : 0.5, url),
        (err) => reject(err instanceof Error ? err : new Error(String(err))),
      );
    });
  }

  /** SkeletonUtils-free clone: SkinnedMesh clone with shared skeleton needs SkeletonUtils */
  cloneModel(asset) {
    if (!asset.animations.length && !this.#hasSkinned(asset.scene)) {
      const scene = asset.scene.clone(true);
      return { scene, animations: [], userData: asset.userData };
    }
    // Use SkeletonUtils.clone for skinned/animated models
    return {
      scene: this.skeletonClone(asset.scene),
      animations: asset.animations,
      userData: asset.userData,
    };
  }

  #hasSkinned(root) {
    let found = false;
    root.traverse((o) => { if (o.isSkinnedMesh) found = true; });
    return found;
  }

  skeletonClone(root) {
    // late-bound to avoid circular import cost; SkeletonUtils.clone handles skins
    const { clone } = this._skeletonUtils || {};
    if (clone) return clone(root);
    return root.clone(true);
  }

  async initSkeletonUtils() {
    const mod = await import('three/addons/utils/SkeletonUtils.js');
    this._skeletonUtils = mod;
  }

  /** Load HDRI → PMREM texture ready for scene.environment */
  async loadHdri(rel, onProgress) {
    const key = `hdri:${rel}`;
    if (this.cache.has(key)) return this.cache.get(key);
    const url = this.url(rel);
    const tex = await new Promise((resolve, reject) => {
      this.rgbe.load(url, resolve, (e) => onProgress && onProgress(e.total ? e.loaded / e.total : 0.5), reject);
    });
    tex.mapping = THREE.EquirectangularReflectionMapping;
    let env = tex;
    if (this.pmrem) {
      env = this.pmrem.fromEquirectangular(tex).texture;
      tex.dispose();
    }
    this.cache.set(key, env);
    return env;
  }

  async loadManifest() {
    const res = await fetch(`${BASE}manifest.json`);
    return res.json();
  }
}
