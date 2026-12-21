export class PhysicsWorld {
  static groundYAt(x, z) { return (x >= -115 && x <= 125 && z >= -105 && z <= 95) ? 0.7 : 0.0; }
}
