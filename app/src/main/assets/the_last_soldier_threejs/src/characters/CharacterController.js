export class CharacterController {
  constructor(entity, mesh) { this.entity = entity; this.mesh = mesh; }
  sync(pos) { this.mesh.position.set(pos[0], pos[1], pos[2]); }
}
