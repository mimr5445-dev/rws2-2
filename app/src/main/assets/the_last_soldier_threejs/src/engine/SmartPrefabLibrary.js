// Smart Prefab Library: save, clone, nest & reuse entire entity subtrees.
export class SmartPrefabLibrary {
  constructor() { this.prefabs = new Map(); }
  register(prefab) { this.prefabs.set(prefab.id, prefab); }
  instantiate(prefabId, offset = [0, 0, 0], newParentId = null) {
    const pf = this.prefabs.get(prefabId);
    if (!pf) return [];
    const idMap = new Map(pf.rootNodes.map(n => [n.id, `ent_${Math.random().toString(36).slice(2, 10)}`]));
    return pf.rootNodes.map(n => {
      const clone = structuredClone(n);
      const isRoot = !n.parentId || !idMap.has(n.parentId);
      clone.id = idMap.get(n.id);
      clone.parentId = isRoot ? newParentId : idMap.get(n.parentId);
      if (isRoot) clone.components.transform.position = clone.components.transform.position.map((v, i) => v + offset[i]);
      return clone;
    });
  }
}
