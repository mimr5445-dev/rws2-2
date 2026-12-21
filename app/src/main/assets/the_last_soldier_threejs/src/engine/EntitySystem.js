// Universal Entity System (Open ECS)
export class Entity {
  constructor({ id, name, parentId = null, tags = [], components = {}, capabilities = [] }) {
    this.id = id;
    this.name = name;
    this.parentId = parentId;
    this.tags = tags;
    this.components = {
      transform: { position: [0, 0, 0], rotationDeg: [0, 0, 0], scale: [1, 1, 1] },
      material: { class: 'FABRIC_MATTE', roughness: 0.9, metallic: 0.02 },
      ...components,
    };
    this.capabilities = new Set(capabilities);
  }
  addComponent(key, data) { this.components[key] = data; return this; }
  hasComponent(key) { return Boolean(this.components[key]); }
  toJSON() {
    return {
      id: this.id, name: this.name, parentId: this.parentId,
      tags: this.tags, components: this.components,
      capabilities: [...this.capabilities],
    };
  }
}

export class EntityRegistry {
  constructor() { this.entities = new Map(); }
  register(entity) { this.entities.set(entity.id, entity); return entity; }
  get(id) { return this.entities.get(id); }
  remove(id) { this.entities.delete(id); }
  all() { return [...this.entities.values()]; }
}
