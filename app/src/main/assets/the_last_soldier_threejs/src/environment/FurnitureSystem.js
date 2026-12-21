import * as THREE from 'three';
import { MaterialLibrary } from './MaterialLibrary.js';
export class FurnitureSystem {
  static populate(scene) {
    const bed = new THREE.Mesh(new THREE.BoxGeometry(194, 24, 218), MaterialLibrary.wood(0x4a2e1e));
    bed.position.set(-98, 52, -132); bed.castShadow = true; scene.add(bed);
    const toyBox = new THREE.Mesh(new THREE.BoxGeometry(54, 20, 42), MaterialLibrary.wood(0xc89f72));
    toyBox.position.set(132, 10, 128); toyBox.name = 'toy_storage_box'; scene.add(toyBox);
  }
}
