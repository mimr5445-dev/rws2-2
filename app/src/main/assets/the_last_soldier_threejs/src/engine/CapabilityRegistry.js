// Capability Registry: infers and validates WHAT any imported or built-in entity can do.
export const CAPABILITY_RULES = {
  WALK: { req: 'humanoid_rig', defaultAction: 'walk' },
  RUN: { req: 'humanoid_rig+physics', defaultAction: 'run' },
  JUMP: { req: 'physics+gravity', defaultAction: 'jump' },
  SPEAK: { req: 'head_bone', defaultAction: 'speak' },
  USE_TOOL: { req: 'hand_or_socket', defaultAction: 'use_tool' },
  INTERACT: { req: 'interactive_rig', defaultAction: 'interact' },
  COMBAT: { req: 'humanoid_rig+tool', defaultAction: 'combat' },
  EXPRESS: { req: 'head_or_torso', defaultAction: 'express' },
  GRIP_HAND: { req: 'finger_chain>=2', defaultAction: 'grip_hand' },
  CLOTH_SIM: { req: 'spring_or_cloth_chain', defaultAction: 'idle' },
  DRIVE: { req: 'wheels>=2', defaultAction: 'drive' },
  FLY: { req: 'ungrounded_physics', defaultAction: 'fly' },
};

export function inferCapabilities(entity) {
  const out = new Set();
  const rig = entity.components.rig;
  const roles = new Set((rig?.bones || []).map(b => b.role));
  const isHumanoid = roles.has('HIPS') && (roles.has('THIGH_L') || roles.has('THIGH_R'));
  const isHand = (rig?.bones || []).filter(b => b.role === 'FINGER_CHAIN').length >= 2;
  const isVehicle = roles.has('WHEEL');
  if (isHumanoid) ['WALK','RUN','JUMP','SPEAK','USE_TOOL','INTERACT','COMBAT','EXPRESS'].forEach(c => out.add(c));
  if (isHand) ['GRIP_HAND','INTERACT','USE_TOOL'].forEach(c => out.add(c));
  if (isVehicle) ['DRIVE','INTERACT'].forEach(c => out.add(c));
  if (entity.components.springChain || roles.has('CLOTH_CHAIN') || roles.has('HAIR_CHAIN')) out.add('CLOTH_SIM');
  return [...out];
}
