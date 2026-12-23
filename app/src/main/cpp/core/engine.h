// engine.h — scene runtime: actors, camera, lighting, update pipeline
#pragma once
#include <algorithm>
#include <map>
#include <memory>
#include <string>
#include <vector>

#include "animator.h"
#include "glb_loader.h"
#include "ik.h"
#include "physics.h"

namespace rakan {

struct Camera {
    Vec3 target{0, 1, 0};
    float distance = 5;
    float yaw = 0.6f;    // radians
    float pitch = 0.35f;
    float fov = 45;      // degrees

    Vec3 eye() const {
        float cp = cosf(pitch), sp = sinf(pitch);
        float cy = cosf(yaw), sy = sinf(yaw);
        Vec3 dir{cp * sy, sp, cp * cy};
        return target + dir * distance;
    }
    Mat4 view() const {
        return Mat4::lookAt(eye(), target, {0, 1, 0});
    }
    Mat4 proj(float aspect) const {
        return Mat4::perspective(deg2rad(fov), aspect, 0.05f, 3000.0f);
    }
    void orbit(float dx, float dy) {
        yaw -= dx * 0.008f;
        pitch = clampf(pitch + dy * 0.008f, -1.45f, 1.45f);
    }
    void zoom(float dz) {
        distance = clampf(distance * expf(-dz * 0.001f), 0.3f, 1500.0f);
    }
    void pan(float dx, float dy) {
        Vec3 fwd = (target - eye()).normalized();
        Vec3 right = fwd.cross({0, 1, 0}).normalized();
        Vec3 up = right.cross(fwd).normalized();
        float k = distance * 0.0012f;
        target += right * (-dx * k) + up * (dy * k);
    }
    void frame(const Bounds& b) {
        if (!b.valid()) return;
        Vec3 size = b.size();
        float maxDim = fmaxf(size.x, fmaxf(size.y, size.z));
        distance = clampf(maxDim * 1.35f, 0.5f, 1200.0f);
        target = b.center();
    }
};

struct Lighting {
    Vec3 hemiSky{0.75f, 0.83f, 1.0f};
    Vec3 hemiGround{0.16f, 0.14f, 0.09f};
    float hemiIntensity = 0.55f;
    Vec3 keyColor{1.0f, 0.95f, 0.87f};
    Vec3 keyDir{0.45f, 0.73f, 0.52f};
    float keyIntensity = 2.1f;
    Vec3 fillColor{0.62f, 0.72f, 1.0f};
    Vec3 fillDir{-0.55f, 0.36f, -0.36f};
    float fillIntensity = 0.7f;
    Vec3 rimColor{1.0f, 0.85f, 0.63f};
    Vec3 rimDir{-0.28f, 0.47f, -0.65f};
    float rimIntensity = 1.1f;
    Vec3 fogColor{0.04f, 0.05f, 0.065f};
    float fogDensity = 0.0f;   // 0 = off
    Vec3 background{0.05f, 0.065f, 0.09f};
    float exposure = 1.05f;

    void applyPreset(int index);
};

struct ActorInstance {
    int id = -1;
    std::string name;
    std::shared_ptr<GltfModel> model;
    std::vector<GltfNode> nodes;   // runtime TRS
    std::vector<int> parents;
    std::vector<Mat4> world;
    std::vector<Quat> worldQuat;
    Animator animator;
    Vec3 rootPos{0, 0, 0};
    float rootYaw = 0;
    float rootScale = 1;
    bool skeletonVisible = false;
    bool jointsVisible = false;
    bool ragdollPausedAnim = false;
    Vec3 tint{1, 1, 1};   // per-actor color multiplier (0..3)
    float emissive = 0;   // 0 = مضاء عادياً، 1 = مادة مضيئة (لا تتأثر بالإضاءة)
    std::vector<IkChain> ikChains;
    std::vector<int> majorJoints;
    std::vector<std::string> majorKeys;
    Bounds bounds;

    Mat4 rootMatrix() const {
        return Mat4::translate(rootPos) *
               Mat4::fromQuat(Quat::fromAxisAngle({0, 1, 0}, rootYaw)) *
               Mat4::scale({rootScale, rootScale, rootScale});
    }
    void refreshWorld();  // implemented in engine.cpp via topological refreshWorldAll
    void computeBounds() {
        bounds = Bounds{};
        Mat4 root = rootMatrix();
        for (size_t i = 0; i < nodes.size(); i++) {
            if (nodes[i].mesh < 0) continue;
            Mat4 w = root * world[i];
            for (int pi : model->meshes[nodes[i].mesh].primitives) {
                const GltfPrimitive& p = model->primitives[pi];
                int step = std::max(1, p.vertexCount / 256);  // حتى 256 عينة لكل بدائية
                for (int v = 0; v < p.vertexCount; v += step) {
                    Vec3 pos{p.positions[v * 3], p.positions[v * 3 + 1], p.positions[v * 3 + 2]};
                    bounds.expand(w.transformPoint(pos));
                }
            }
        }
    }
};

class Engine {
public:
    Camera camera;
    Lighting lighting;
    PhysicsSystem physics;

    // model cache — key: asset path
    int createActor(const std::string& assetPath, const uint8_t* data, size_t size,
                    const std::string& name, std::string& err);
    // مكعب وحدة (primitive) — للمباني والديكور: حجم غير منتظم عبر تحجيم العقدة
    int createBoxActor(const std::string& name, std::string& err);
    bool removeActor(int id);
    ActorInstance* actor(int id);
    const std::vector<std::unique_ptr<ActorInstance>>& actors() const { return actors_; }

    void update(float dt);

    // --- animation ---
    bool playClip(int id, const std::string& clip, float fade, float speed, bool loop);
    bool stopClip(int id, float fade);
    void setTimeScale(int id, float t);
    std::string actorInfoJson(int id) const;   // clips, bones
    std::string sceneJson() const;

    // --- smart bones ---
    bool enableIk(int id, const std::string& chainId, Vec3 target);
    bool moveIkTarget(int id, const std::string& chainId, Vec3 target);
    bool disableIk(int id, const std::string& chainId);
    bool addSpringChain(int id, int boneNode, int depth);
    bool toggleRagdoll(int id);

    // --- picking (AABB ray test) ---
    int pickActor(const Vec3& rayOrigin, const Vec3& rayDir) const;
    int selectedActor = -1;

    void setGridVisible(bool v) { gridVisible_ = v; }
    bool gridVisible() const { return gridVisible_; }
    void setSkeletonAll(bool v);
    void setJointsAll(bool v);

private:
    std::vector<std::unique_ptr<ActorInstance>> actors_;
    std::map<std::string, std::shared_ptr<GltfModel>> cache_;
    int nextId_ = 1;
    bool gridVisible_ = true;
};

// name-based detection of major joints for ragdoll (returns keys+nodes)
void detectMajorJoints(const GltfModel& model, std::vector<int>& nodesOut,
                       std::vector<std::string>& keysOut);

} // namespace rakan
