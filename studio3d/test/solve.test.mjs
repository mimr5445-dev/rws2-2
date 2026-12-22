import test from 'node:test'; import assert from 'node:assert/strict';
import { solveActor, Path, gaitFor, wrap } from '../src/solve.js'; import { classifyBone } from '../src/rig.js';
const C = { idle: { duration: 4, loop: true, hasRoot: false }, walk: { duration: 1, loop: true, hasRoot: true, travel: [0, 0, 1.2], yaw: 0, stride: 1.2, rootAt: (t) => [0, 1.2 * t, 0] },
  sit: { duration: 2, loop: false, hasRoot: true, travel: [0, 0, -0.5], yaw: 0, rootAt: (t) => [0, -0.25 * Math.min(t, 2), 0] },
  turn: { duration: 1, loop: false, hasRoot: true, travel: [0, 0, 0], yaw: Math.PI / 2, rootAt: (t) => [0, 0, (Math.PI / 2) * Math.min(1, t)] } };
const clip = (n) => C[n] || null; const near = (a, b, e = 1e-3) => assert.ok(Math.abs(a - b) < e, `${a} != ${b}`);
test('a move reaches its mark exactly and never jumps', () => {
  const s = solveActor({ start: { x: 0, z: 0, yaw: 0 }, moves: [{ t0: 1, t1: 5, pts: [[2, 2], [4, 0]] }] }, clip);
  near(s.rootAt(0).x, 0); near(s.rootAt(5).x, 4); near(s.rootAt(9).x, 4); near(s.rootAt(9).z, 0);
  let p = s.rootAt(0); for (let t = 0; t < 6; t += 1 / 60) { const q = s.rootAt(t); assert.ok(Math.hypot(q.x - p.x, q.z - p.z) < 0.05); p = q; }
});
test('root motion loops, turns and chains', () => {
  const s = solveActor({ blocks: [{ clip: 'walk', t0: 0, dur: 2.5 }, { clip: 'turn', t0: 3, dur: 1 }, { clip: 'walk', t0: 5, dur: 1 }] }, clip);
  near(s.rootAt(2.5).z, 3); near(s.rootAt(4.5).yaw, Math.PI / 2); near(s.rootAt(6).x, 1.2); near(s.rootAt(6).z, 3);
});
test('evaluation does not depend on the order of evaluation', () => {
  const s = solveActor({ blocks: [{ clip: 'sit', t0: 1, dur: 2, hold: true }] }, clip);
  const a = JSON.stringify(s.layersAt(1.1).map((l) => [l.t, l.w])); s.layersAt(9); s.layersAt(0); assert.equal(JSON.stringify(s.layersAt(1.1).map((l) => [l.t, l.w])), a);
  assert.equal(s.layersAt(8)[0].t, 2); near(s.rootAt(8).z, -0.5);
});
test('gait follows speed', () => { assert.equal(gaitFor(1.05), 'walk'); assert.equal(gaitFor(2.9), 'run'); assert.equal(gaitFor(6), 'sprint'); });
test('path length', () => near(new Path([[0, 0], [3, 4]]).length, 5));
test('wrap', () => near(wrap(3 * Math.PI), -Math.PI, 1e-6));
test('bone names of common rigs', () => {
  const T = { 'mixamorig:LeftForeArm': 'lLowerArm', mixamorigRightUpLeg: 'rThigh', mixamorigLeftHandIndex2: 'lIndex2', 'Bip01_L_UpperArm': 'lUpperArm', 'Bip01 R Finger12': 'rIndex3', 'Bip01_R_Finger0': 'rThumb1',
    thigh_l: 'lThigh', index_02_r: 'rIndex2', 'J_Bip_C_Hips': 'hips', 'J_Bip_R_LowerLeg': 'rCalf', LeftUpLeg: 'lThigh', LeftLeg: 'lCalf', 'DEF-upper_armL': 'lUpperArm', 'upper_arm.R': 'rUpperArm', spine_02: 'spine*', HeadTop_End: null, ball_l: 'lToe', Bip01_REye: 'rEye', Bip01_MJaw: 'jaw', RightToeBase: 'rToe', leftHand: 'lHand', RightShoulder: 'rShoulder', mixamorigSpine1: 'spine*' };
  for (const k in T) assert.equal(classifyBone(k), T[k], k);
});
