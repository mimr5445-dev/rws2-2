import * as THREE from 'three';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import { OBJLoader } from 'three/examples/jsm/loaders/OBJLoader.js';
import { inferCapabilities } from './CapabilityRegistry.js';

// Open Asset Importer: normalizes units (m <-> cm), calibrates PBR materials, and auto-maps semantic bones.
export function classifyBoneRole(name = '') {
  const n = name.toLowerCase();
  if (/finger|thumb|index|middle|ring|pinky/.test(n)) return 'FINGER_CHAIN';
  if (/cloak|cape|cloth|skirt|scarf/.test(n)) return 'CLOTH_CHAIN';
  if (/hair|ponytail/.test(n)) return 'HAIR_CHAIN';
  if (/wheel|tire/.test(n)) return 'WHEEL';
  if (/hip|pelvis/.test(n)) return 'HIPS';
  if (/spine|torso|chest/.test(n)) return 'SPINE';
  if (/neck/.test(n)) return 'NECK';
  if (/head/.test(n)) return 'HEAD';
  if (/thigh|upleg/.test(n)) return /r\b|right/.test(n) ? 'THIGH_R' : 'THIGH_L';
  if (/shin|calf|leg|knee/.test(n)) return /r\b|right/.test(n) ? 'SHIN_R' : 'SHIN_L';
  if (/arm|shoulder/.test(n)) return /r\b|right/.test(n) ? 'ARM_R' : 'ARM_L';
  if (/hand|wrist/.test(n)) return /r\b|right/.test(n) ? 'HAND_R' : 'HAND_L';
  return 'UNKNOWN';
}

export function calibratePBR(material) {
  const n = (material.name || '').toLowerCase();
  if (/cloth|fabric|uniform|cape/.test(n)) { material.roughness = Math.max(material.roughness ?? 0.9, 0.85); material.metalness = 0.02; }
  else if (/skin|hand|face/.test(n)) { material.roughness = 0.62; material.metalness = 0.0; }
  else if (/wood|plank/.test(n)) { material.roughness = 0.78; material.metalness = 0.0; }
  else if (/metal|steel|iron/.test(n)) { material.roughness = 0.34; material.metalness = 0.85; }
  else { material.roughness = Math.max(material.roughness ?? 0.7, 0.65); } // avoid toy plastic shine
}

export async function importAsset(url, targetHeightCm = 10) {
  const ext = url.split('.').pop().toLowerCase();
  const root = ext === 'obj' ? await new OBJLoader().loadAsync(url) : (await new GLTFLoader().loadAsync(url)).scene;
  const bones = [];
  root.traverse((obj) => {
    if (obj.isMesh && obj.material) {
      Array.isArray(obj.material) ? obj.material.forEach(calibratePBR) : calibratePBR(obj.material);
      obj.castShadow = true; obj.receiveShadow = true;
    }
    if (obj.isBone) bones.push({ name: obj.name, role: classifyBoneRole(obj.name) });
  });
  const box = new THREE.Box3().setFromObject(root);
  const size = new THREE.Vector3(); box.getSize(size);
  const scale = targetHeightCm / Math.max(size.y, 0.001);
  root.scale.multiplyScalar(scale);
  const capabilities = inferCapabilities({ components: { rig: { bones }, springChain: bones.some(b => b.role === 'CLOTH_CHAIN') } });
  return { root, bones, scale, capabilities };
}
