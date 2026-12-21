import * as THREE from 'three';

// Hierarchical Scene Graph mapping Entity parent-child trees directly onto THREE.Group nodes.
export class SceneGraph {
  constructor(threeScene) {
    this.scene = threeScene;
    this.nodes = new Map();
    this.objects = new Map();
  }
  addEntity(entity, object3d = new THREE.Group()) {
    object3d.name = entity.name;
    const [px, py, pz] = entity.components.transform.position;
    const [rx, ry, rz] = entity.components.transform.rotationDeg;
    const [sx, sy, sz] = entity.components.transform.scale;
    object3d.position.set(px, py, pz);
    object3d.rotation.set(rx * Math.PI / 180, ry * Math.PI / 180, rz * Math.PI / 180);
    object3d.scale.set(sx, sy, sz);
    const parentObj = entity.parentId && this.objects.get(entity.parentId) ? this.objects.get(entity.parentId) : this.scene;
    parentObj.add(object3d);
    this.nodes.set(entity.id, entity);
    this.objects.set(entity.id, object3d);
    return object3d;
  }
  reparent(id, newParentId) {
    const obj = this.objects.get(id);
    if (!obj) return false;
    const target = newParentId && this.objects.get(newParentId) ? this.objects.get(newParentId) : this.scene;
    target.attach(obj);
    this.nodes.get(id).parentId = newParentId;
    return true;
  }
  exportJSON() {
    return JSON.stringify({ schema: 'rakan.scene', unit: 'cm', entities: [...this.nodes.values()].map(e => e.toJSON()) }, null, 2);
  }
}
