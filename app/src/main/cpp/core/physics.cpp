// physics.cpp — spring bones + ragdoll (verlet)
#include "physics.h"

#include <algorithm>
#include <cmath>

namespace rakan {
namespace {

Vec3 nodeWorldPos(const std::vector<Mat4>& world, int node) {
    return world[node].transformPoint({0, 0, 0});
}

} // namespace

void PhysicsSystem::addSpringChain(int actorId, const std::vector<int>& boneNodes,
                                   const std::vector<GltfNode>& nodes,
                                   const std::vector<Mat4>& world) {
    ChainEntry e;
    e.actorId = actorId;
    SpringChain& c = e.chain;
    c.bones = boneNodes;
    c.stiffness = params.stiffness;
    c.damping = params.damping;
    c.pos.clear();
    c.prev.clear();
    for (int b : boneNodes) {
        Vec3 p = nodeWorldPos(world, b);
        c.pos.push_back(p);
        c.prev.push_back(p);
    }
    c.restLen.clear();
    for (size_t i = 0; i + 1 < c.pos.size(); i++) {
        c.restLen.push_back(c.pos[i].distance(c.pos[i + 1]));
    }
    c.valid = c.pos.size() >= 2 && !c.restLen.empty();
    if (c.valid) chains_.push_back(std::move(e));
    (void)nodes;
}

void PhysicsSystem::clearSprings(int actorId) {
    chains_.erase(std::remove_if(chains_.begin(), chains_.end(),
                                 [&](const ChainEntry& e) { return e.actorId == actorId; }),
                  chains_.end());
}

void PhysicsSystem::clearAllSprings() {
    chains_.clear();
}

void PhysicsSystem::setStiffnessAll(float v) {
    params.stiffness = v;
    for (auto& e : chains_) e.chain.stiffness = v;
}

void PhysicsSystem::setDampingAll(float v) {
    params.damping = v;
    for (auto& e : chains_) e.chain.damping = v;
}

bool PhysicsSystem::toggleRagdoll(int actorId, std::vector<GltfNode>& nodes,
                                  const std::vector<Mat4>& world,
                                  const std::vector<int>& jointNodes,
                                  const std::vector<std::string>& jointKeys) {
    auto it = ragdolls_.find(actorId);
    if (it != ragdolls_.end()) {
        // restore
        Ragdoll& r = it->second;
        for (size_t i = 0; i < r.points.size(); i++) {
            int n = r.points[i].node;
            if (n >= 0 && n < (int)nodes.size()) {
                nodes[n].rotation = r.restQuat[i];
                nodes[n].translation = r.restT[i];
            }
        }
        ragdolls_.erase(it);
        return false;
    }
    Ragdoll r;
    for (size_t i = 0; i < jointNodes.size(); i++) {
        int n = jointNodes[i];
        if (n < 0 || n >= (int)nodes.size()) continue;
        RagdollPoint p;
        p.key = i < jointKeys.size() ? jointKeys[i] : ("p" + std::to_string(i));
        p.node = n;
        p.pos = nodeWorldPos(world, n);
        p.prev = p.pos;
        r.points.push_back(p);
        r.restQuat.push_back(nodes[n].rotation);
        r.restT.push_back(nodes[n].translation);
    }
    // links: named pairs (hips-chest-head, hips-knees-feet …)
    auto findKey = [&](const std::string& k) -> int {
        for (size_t i = 0; i < r.points.size(); i++)
            if (r.points[i].key == k) return (int)i;
        return -1;
    };
    std::vector<std::pair<std::string, std::string>> pairs = {
        {"hips", "chest"}, {"chest", "head"}, {"hips", "head"},
        {"hips", "kneeL"}, {"kneeL", "footL"},
        {"hips", "kneeR"}, {"kneeR", "footR"},
        {"chest", "elbowL"}, {"elbowL", "handL"},
        {"chest", "elbowR"}, {"elbowR", "handR"},
    };
    for (auto& pr : pairs) {
        int a = findKey(pr.first), b = findKey(pr.second);
        if (a >= 0 && b >= 0) {
            RagdollLink l;
            l.a = a;
            l.b = b;
            l.len = r.points[a].pos.distance(r.points[b].pos);
            if (l.len > 1e-6f) r.links.push_back(l);
        }
    }
    // fallback: connect sequential points if no named pairs matched
    if (r.links.empty()) {
        for (size_t i = 0; i + 1 < r.points.size(); i++) {
            RagdollLink l;
            l.a = (int)i;
            l.b = (int)i + 1;
            l.len = r.points[i].pos.distance(r.points[i + 1].pos);
            r.links.push_back(l);
        }
    }
    r.active = true;
    ragdolls_[actorId] = std::move(r);
    return true;
}

void PhysicsSystem::update(float dt, std::vector<GltfNode>& nodes,
                           std::vector<Mat4>& world,
                           std::vector<Quat>& worldQuat,
                           const std::vector<int>& parents,
                           int actorId) {
    windTime_ += dt;
    float g = params.gravity;
    float wind = params.wind;

    // ---------- spring chains ----------
    for (auto& e : chains_) {
        if (e.actorId != actorId || !e.chain.valid) continue;
        if (ragdolls_.count(actorId)) continue;
        SpringChain& c = e.chain;

        // root follows animation
        Vec3 rootTarget = nodeWorldPos(world, c.bones[0]);
        c.pos[0] = rootTarget;
        c.prev[0] = rootTarget;

        for (size_t i = 1; i < c.pos.size(); i++) {
            Vec3 target = nodeWorldPos(world, c.bones[i]);
            Vec3 vel = (c.pos[i] - c.prev[i]) * (1.0f - c.damping);
            c.prev[i] = c.pos[i];
            c.pos[i] += vel;
            c.pos[i].y += g * c.gravityScale * dt * dt;
            if (wind != 0) {
                float w = sinf(windTime_ * 1.7f + (float)i * 0.6f) * 0.5f + 0.5f;
                c.pos[i].x += cosf(windTime_ * 0.9f) * wind * 0.0012f * (0.5f + w);
                c.pos[i].z += sinf(windTime_ * 1.3f) * wind * 0.0012f * (0.5f + w);
            }
            c.pos[i] += (target - c.pos[i]) * c.stiffness;
        }
        // length constraints
        for (int it = 0; it < 2; it++) {
            for (size_t i = 0; i + 1 < c.pos.size(); i++) {
                Vec3 d = c.pos[i + 1] - c.pos[i];
                float dist = d.length();
                if (dist < 1e-6f) continue;
                float diff = (dist - c.restLen[i]) / dist;
                if (i == 0) {
                    c.pos[i + 1] -= d * diff;
                } else {
                    c.pos[i] += d * (diff * 0.5f);
                    c.pos[i + 1] -= d * (diff * 0.5f);
                }
            }
        }
        // ground
        for (size_t i = 1; i < c.pos.size(); i++) {
            if (c.pos[i].y < params.groundY + 0.01f) c.pos[i].y = params.groundY + 0.01f;
        }
        // orient bones (root → leaf), refreshing pose after each aim
        for (size_t i = 0; i < c.bones.size(); i++) {
            int bone = c.bones[i];
            int child = (i + 1 < c.bones.size()) ? c.bones[i + 1] : -1;
            Vec3 desired;
            if (child >= 0) {
                desired = c.pos[i + 1] - c.pos[i];
            } else if (i > 0) {
                desired = c.pos[i] - c.pos[i - 1];
            } else continue;
            Vec3 cur;
            if (child >= 0) {
                cur = nodeWorldPos(world, child) - nodeWorldPos(world, bone);
            } else if (i > 0) {
                cur = nodeWorldPos(world, bone) - nodeWorldPos(world, c.bones[i - 1]);
            } else continue;
            aimNodeWorld(nodes, worldQuat, parents, bone, cur, desired);
            refreshWorldAll(nodes, parents, world, worldQuat);
        }
    }

    // ---------- ragdoll ----------
    auto it = ragdolls_.find(actorId);
    if (it != ragdolls_.end()) {
        Ragdoll& r = it->second;
        float damp = 0.985f;
        for (auto& p : r.points) {
            Vec3 vel = (p.pos - p.prev) * damp;
            p.prev = p.pos;
            p.pos += vel;
            p.pos.y += g * dt * dt;
        }
        for (int iter = 0; iter < 4; iter++) {
            for (auto& l : r.links) {
                RagdollPoint& a = r.points[l.a];
                RagdollPoint& b = r.points[l.b];
                Vec3 d = b.pos - a.pos;
                float dist = d.length();
                if (dist < 1e-6f) continue;
                float diff = (dist - l.len) / dist;
                Vec3 corr = d * (diff * 0.5f);
                a.pos += corr;
                b.pos -= corr;
            }
            for (auto& p : r.points) {
                float minY = params.groundY + p.radius * 0.5f;
                if (p.pos.y < minY) {
                    p.pos.y = minY;
                    p.prev.x += (p.pos.x - p.prev.x) * 0.25f;
                    p.prev.z += (p.pos.z - p.prev.z) * 0.25f;
                }
            }
        }
        refreshWorldAll(nodes, parents, world, worldQuat);
        for (auto& l : r.links) {
            int bone = r.points[l.a].node;
            int child = r.points[l.b].node;
            if (bone < 0 || child < 0) continue;
            Vec3 cur = nodeWorldPos(world, child) - nodeWorldPos(world, bone);
            Vec3 desired = r.points[l.b].pos - r.points[l.a].pos;
            aimNodeWorld(nodes, worldQuat, parents, bone, cur, desired);
            refreshWorldAll(nodes, parents, world, worldQuat);
        }
    }
}

} // namespace rakan
