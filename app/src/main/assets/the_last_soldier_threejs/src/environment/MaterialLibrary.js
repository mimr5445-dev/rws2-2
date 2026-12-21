import * as THREE from 'three';
export const MaterialLibrary = {
  fabric: (hex) => new THREE.MeshStandardMaterial({ color: hex, roughness: 0.92, metalness: 0.02 }),
  wood: (hex) => new THREE.MeshStandardMaterial({ color: hex, roughness: 0.78, metalness: 0.0 }),
  skin: (hex = 0xd8ab8c) => new THREE.MeshStandardMaterial({ color: hex, roughness: 0.62, metalness: 0.0 }),
  metal: (hex) => new THREE.MeshStandardMaterial({ color: hex, roughness: 0.34, metalness: 0.85 }),
};
