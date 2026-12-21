import * as THREE from 'three';
import { LENS_PRESETS } from './LensPresets.js';
export class CameraDirector {
  constructor() { this.camera = new THREE.PerspectiveCamera(42, window.innerWidth / window.innerHeight, 1.5, 1200); }
  apply(state) {
    const preset = LENS_PRESETS[state.shot.code] || { fov: 42 };
    this.camera.fov = preset.fov;
    this.camera.updateProjectionMatrix();
    if (state.shot.code === 'SH09' || state.shot.code === 'SH10') {
      this.camera.position.set(112, 20, 168);
      this.camera.lookAt(132, 12, 128);
    } else {
      this.camera.position.set(-18 + state.localT * 12, 8.5, 52);
      this.camera.lookAt(2, 5.5, 16);
    }
  }
}
