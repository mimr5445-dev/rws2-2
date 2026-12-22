// Phones with little memory, or where the studio already died while loading, start lighter.
const store = () => { try { return globalThis.localStorage || {}; } catch { return {}; } };

/** Call once at start: a load that never finished means the page was killed during it. */
export function checkLastRun() { const s = store(); if (s.loading) { s.crashed = '1'; delete s.loading; delete s.q; } }
export const loading = (on) => { if (on) store().loading = '1'; else delete store().loading; };
export const weak = () => !!store().crashed || (globalThis.navigator?.deviceMemory || 8) <= 4;
export const HEAVY = new Set(['city']);
export const startPlace = () => (weak() ? 'village' : 'city');
