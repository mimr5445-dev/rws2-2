import * as THREE from 'three';
import { MaterialLibrary } from './MaterialLibrary.js';
import { FurnitureSystem } from './FurnitureSystem.js';
export class BedroomBuilder {
  static build(scene) {
    const floor = new THREE.Mesh(new THREE.BoxGeometry(400, 2, 500), MaterialLibrary.wood(0x3f2e22));
    floor.position.set(0, -1, 0); floor.receiveShadow = true; scene.add(floor);
    const rug = new THREE.Mesh(new THREE.BoxGeometry(240, 0.7, 200), MaterialLibrary.fabric(0x4e4741));
    rug.position.set(5, 0.35, -5); rug.receiveShadow = true; scene.add(rug);
    FurnitureSystem.populate(scene);
  }
}
