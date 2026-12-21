import * as THREE from 'three';
import { MaterialLibrary } from '../environment/MaterialLibrary.js';
export class CharacterFactory {
  static createSoldier({ color = 0x7a2a2d, injured = false }) {
    const g = new THREE.Group();
    const torso = new THREE.Mesh(new THREE.BoxGeometry(2.7, 3.0, 1.6), MaterialLibrary.fabric(color));
    torso.position.y = 6.2; torso.castShadow = true; g.add(torso);
    const head = new THREE.Mesh(new THREE.SphereGeometry(0.85, 16, 16), MaterialLibrary.skin(0xc69a7b));
    head.position.y = 8.8; g.add(head);
    if (injured) {
      const patch = new THREE.Mesh(new THREE.BoxGeometry(1.0, 1.0, 0.35), MaterialLibrary.fabric(0xd2cbb8));
      patch.position.set(-0.75, 6.6, 0.78); g.add(patch);
    }
    return g;
  }
}
