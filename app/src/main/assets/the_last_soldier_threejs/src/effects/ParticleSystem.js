export class ParticleSystem { constructor(max = 64) { this.max = max; this.items = []; } clear() { this.items.length = 0; } }
