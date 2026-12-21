import * as THREE from 'three';
export class FrameRenderer {
  constructor(container) {
    this.webgl = new THREE.WebGLRenderer({ antialias: true, preserveDrawingBuffer: true });
    this.webgl.setSize(window.innerWidth, window.innerHeight);
    this.webgl.shadowMap.enabled = true;
    this.webgl.toneMapping = THREE.ACESFilmicToneMapping;
    this.webgl.toneMappingExposure = 1.05;
    container.appendChild(this.webgl.domElement);
  }
  render(scene, camera) { this.webgl.render(scene, camera); }
}
