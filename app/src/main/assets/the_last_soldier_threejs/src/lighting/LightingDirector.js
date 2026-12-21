import * as THREE from 'three';
export class LightingDirector {
  constructor(scene) {
    this.key = new THREE.DirectionalLight(0xc8dcf4, 0.9);
    this.key.position.set(160, 170, -20);
    this.key.castShadow = true;
    this.amb = new THREE.AmbientLight(0x28303d, 0.65);
    scene.add(this.key, this.amb);
  }
  apply(warmth) {
    this.key.color.setRGB(0.78 + 0.22 * warmth, 0.84 + 0.06 * warmth, 0.95 - 0.23 * warmth);
    this.key.intensity = 0.68 + 0.55 * warmth;
    this.amb.intensity = 0.45 + 0.45 * warmth;
  }
}
