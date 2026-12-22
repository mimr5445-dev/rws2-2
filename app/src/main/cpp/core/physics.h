// physics.h — verlet spring bones, ragdoll, gravity & wind
#pragma once
#include <map>
#include <string>
#include <vector>

#include "glb_loader.h"
#include "ik.h"

namespace rakan {

struct SpringChain {
    std::vector<int> bones;          // node indices, root → leaf
    std::vector<Vec3> pos, prev;     // particles (world)
    std::vector<float> restLen;
    float stiffness = 0.35f;
    float damping = 0.12f;
    float gravityScale = 1.0f;
    bool valid = false;
};

struct RagdollPoint {
    std::string key;
    int node = -1;
    Vec3 pos, prev;
    float radius = 0.08f;
};

struct RagdollLink {
    int a = 0, b = 0;
    float len = 0;
};

struct Ragdoll {
    std::vector<RagdollPoint> points;
    std::vector<RagdollLink> links;
    std::vector<Quat> restQuat;
    std::vector<Vec3> restT;
    bool active = true;
};

struct PhysicsParams {
    float gravity = -9.8f;
    float wind = 0;
    float stiffness = 0.35f;
    float damping = 0.12f;
    float groundY = 0;
};

class PhysicsSystem {
public:
    struct ChainEntry {
        SpringChain chain;
        int actorId = -1;
    };

    PhysicsParams params;

    // spring chains
    void addSpringChain(int actorId, const std::vector<int>& boneNodes,
                        const std::vector<GltfNode>& nodes,
                        const std::vector<Mat4>& world);
    void clearSprings(int actorId);
    void clearAllSprings();
    int springCount() const { return (int)chains_.size(); }
    const std::vector<ChainEntry>& chains() const { return chains_; }

    // ragdoll
    bool toggleRagdoll(int actorId, std::vector<GltfNode>& nodes,
                       const std::vector<Mat4>& world,
                       const std::vector<int>& jointNodes /* major joints */,
                       const std::vector<std::string>& jointKeys);
    bool ragdollActive(int actorId) const { return ragdolls_.count(actorId) > 0; }
    void removeRagdoll(int actorId) { ragdolls_.erase(actorId); }

    void update(float dt, std::vector<GltfNode>& nodes,
                std::vector<Mat4>& world,
                std::vector<Quat>& worldQuat,
                const std::vector<int>& parents,
                int actorId);

    void setStiffnessAll(float v);
    void setDampingAll(float v);

private:
    std::vector<ChainEntry> chains_;
    std::map<int, Ragdoll> ragdolls_;
    float windTime_ = 0;
};

} // namespace rakan
