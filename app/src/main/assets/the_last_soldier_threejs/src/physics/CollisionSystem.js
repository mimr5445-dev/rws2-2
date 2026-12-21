export class CollisionSystem {
  static separatePair(a, b, minSep = 4.6) {
    const dx = b.x - a.x; const dz = b.z - a.z;
    const d = Math.hypot(dx, dz) || 0.001;
    if (d < minSep) { const push = (minSep - d) * 0.5; a.x -= dx / d * push; a.z -= dz / d * push; b.x += dx / d * push; b.z += dz / d * push; }
  }
}
