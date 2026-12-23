// engine.cpp — scene runtime implementation
#include "engine.h"

#include <cctype>
#include <cmath>
#include <cstdio>
#include <sstream>

namespace rakan {

void ActorInstance::refreshWorld() {
    refreshWorldAll(nodes, parents, world, worldQuat);
}

namespace {

std::string lowerStr(const std::string& s) {
    std::string o = s;
    for (auto& c : o) c = (char)tolower((unsigned char)c);
    return o;
}
bool has(const std::string& hay, const std::string& n) {
    return hay.find(n) != std::string::npos;
}

std::string jsonEscape(const std::string& s) {
    std::string o;
    for (char c : s) {
        if (c == '"' || c == '\\') { o += '\\'; o += c; }
        else if ((unsigned char)c < 0x20) {
            char buf[8];
            snprintf(buf, sizeof(buf), "\\u%04x", c);
            o += buf;
        } else o += c;
    }
    return o;
}

} // namespace

void Lighting::applyPreset(int index) {
    switch (index) {
        case 1:  // day
            hemiSky = {0.75f, 0.89f, 1.0f}; hemiGround = {0.54f, 0.48f, 0.36f};
            hemiIntensity = 0.7f;
            keyColor = {1.0f, 0.96f, 0.9f}; keyDir = {0.5f, 0.8f, 0.35f}; keyIntensity = 3.2f;
            fillIntensity = 0.8f; rimIntensity = 0.5f;
            fogColor = {0.81f, 0.89f, 0.95f}; fogDensity = 0.12f;
            background = {0.62f, 0.78f, 0.91f};
            exposure = 1.0f;
            break;
        case 2:  // sunset
            hemiSky = {1.0f, 0.7f, 0.48f}; hemiGround = {0.17f, 0.11f, 0.07f};
            hemiIntensity = 0.5f;
            keyColor = {1.0f, 0.6f, 0.27f}; keyDir = {-0.7f, 0.28f, 0.55f}; keyIntensity = 3.0f;
            fillColor = {0.37f, 0.5f, 1.0f}; fillIntensity = 0.6f;
            rimColor = {1.0f, 0.82f, 0.63f}; rimIntensity = 1.4f;
            fogColor = {0.85f, 0.53f, 0.31f}; fogDensity = 0.16f;
            background = {0.88f, 0.53f, 0.31f};
            exposure = 1.1f;
            break;
        case 3:  // night
            hemiSky = {0.15f, 0.21f, 0.31f}; hemiGround = {0.04f, 0.05f, 0.08f};
            hemiIntensity = 0.35f;
            keyColor = {0.62f, 0.72f, 1.0f}; keyDir = {-0.42f, 0.85f, -0.55f}; keyIntensity = 1.5f;
            fillColor = {0.2f, 0.27f, 0.4f}; fillIntensity = 0.5f;
            rimColor = {0.4f, 0.53f, 0.8f}; rimIntensity = 0.8f;
            fogColor = {0.04f, 0.07f, 0.13f}; fogDensity = 0.2f;
            background = {0.03f, 0.05f, 0.09f};
            exposure = 1.15f;
            break;
        case 4:  // noir
            hemiSky = {0.13f, 0.13f, 0.13f}; hemiGround = {0.02f, 0.02f, 0.02f};
            hemiIntensity = 0.18f;
            keyColor = {1.0f, 1.0f, 1.0f}; keyDir = {0.32f, 0.75f, 0.28f}; keyIntensity = 3.6f;
            fillIntensity = 0.0f;
            rimColor = {0.67f, 0.71f, 0.78f}; rimIntensity = 1.2f;
            fogColor = {0.0f, 0.0f, 0.0f}; fogDensity = 0.32f;
            background = {0.0f, 0.0f, 0.0f};
            exposure = 1.1f;
            break;
        default:  // studio
            hemiSky = {0.75f, 0.83f, 1.0f}; hemiGround = {0.16f, 0.14f, 0.09f};
            hemiIntensity = 0.55f;
            keyColor = {1.0f, 0.95f, 0.87f}; keyDir = {0.45f, 0.73f, 0.52f}; keyIntensity = 2.1f;
            fillColor = {0.62f, 0.72f, 1.0f}; fillDir = {-0.55f, 0.36f, -0.36f}; fillIntensity = 0.7f;
            rimColor = {1.0f, 0.85f, 0.63f}; rimDir = {-0.28f, 0.47f, -0.65f}; rimIntensity = 1.1f;
            fogColor = {0.04f, 0.05f, 0.065f}; fogDensity = 0.0f;
            background = {0.05f, 0.065f, 0.09f};
            exposure = 1.05f;
            break;
    }
}

void detectMajorJoints(const GltfModel& model, std::vector<int>& nodesOut,
                       std::vector<std::string>& keysOut) {
    nodesOut.clear();
    keysOut.clear();
    struct Spec {
        const char* key;
        std::vector<std::string> names;
    };
    std::vector<Spec> specs = {
        {"hips", {"hips", "pelvis", "spine_01", "root"}},
        {"chest", {"spine_02", "chest", "torso", "spine1", "spine_01"}},
        {"head", {"head", "neck"}},
        {"kneeL", {"leftleg", "leftshin", "shin_l", "calf_l", "left_lower_leg", "knee_l"}},
        {"footL", {"leftfoot", "foot_l", "left_foot"}},
        {"kneeR", {"rightleg", "rightshin", "shin_r", "calf_r", "right_lower_leg", "knee_r"}},
        {"footR", {"rightfoot", "foot_r", "right_foot"}},
        {"elbowL", {"leftforearm", "forearm_l", "left_lower_arm", "elbow_l"}},
        {"handL", {"lefthand", "hand_l", "left_hand"}},
        {"elbowR", {"rightforearm", "forearm_r", "right_lower_arm", "elbow_r"}},
        {"handR", {"righthand", "hand_r", "right_hand"}},
    };
    std::vector<bool> used(model.nodes.size(), false);
    for (const auto& s : specs) {
        // prefer the SHORTEST matching name (e.g. "LeftHand" over "LeftHandThumb4")
        int found = -1;
        size_t bestLen = (size_t)-1;
        for (size_t i = 0; i < model.nodes.size(); i++) {
            if (used[i]) continue;
            std::string n = lowerStr(model.nodes[i].name);
            for (const auto& k : s.names) {
                if (has(n, k) && n.size() < bestLen) { found = (int)i; bestLen = n.size(); break; }
            }
        }
        if (found >= 0) {
            used[found] = true;
            nodesOut.push_back(found);
            keysOut.push_back(s.key);
        }
    }
    // ensure at least 4 points exist for a meaningful ragdoll
    if (nodesOut.size() < 4) {
        nodesOut.clear();
        keysOut.clear();
        std::vector<std::string> keys = {"hips", "chest", "kneeL", "kneeR", "footL", "footR", "elbowL", "elbowR", "handL", "handR", "head"};
        for (size_t i = 0; i < model.nodes.size() && nodesOut.size() < 10; i++) {
            if (model.nodes[i].children.empty() && nodesOut.size() < 10) {
                nodesOut.push_back((int)i);
                keysOut.push_back(keys[nodesOut.size() - 1]);
            }
        }
    }
}

// مكعب وحدة مشترك (يُبنى مرة واحدة) — النقطة المفردة القابلة للمشاركة عبر كل المباني
static std::shared_ptr<GltfModel> buildCubeModel() {
    static std::shared_ptr<GltfModel> cube;
    if (cube) return cube;
    auto m = std::make_shared<GltfModel>();
    GltfPrimitive p;
    // 24 رأساً (4 لكل وجه) لإضاءة صحيحة + 36 فهرساً
    const float P[72] = {
        // +Z
        -1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1,
        // -Z
        1, -1, -1, -1, -1, -1, -1, 1, -1, 1, 1, -1,
        // +X
        1, -1, 1, 1, -1, -1, 1, 1, -1, 1, 1, 1,
        // -X
        -1, -1, -1, -1, -1, 1, -1, 1, 1, -1, 1, -1,
        // +Y
        -1, 1, 1, 1, 1, 1, 1, 1, -1, -1, 1, -1,
        // -Y
        -1, -1, -1, 1, -1, -1, 1, -1, 1, -1, -1, 1,
    };
    const float N[72] = {
        0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1,
        0, 0, -1, 0, 0, -1, 0, 0, -1, 0, 0, -1,
        1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0,
        -1, 0, 0, -1, 0, 0, -1, 0, 0, -1, 0, 0,
        0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0,
        0, -1, 0, 0, -1, 0, 0, -1, 0, 0, -1, 0,
    };
    p.positions.assign(P, P + 72);
    p.normals.assign(N, N + 72);
    p.uvs = std::vector<float>(48, 0.f);
    p.vertexCount = 24;
    const uint32_t I[36] = {
        0, 1, 2, 0, 2, 3,       4, 5, 6, 4, 6, 7,
        8, 9, 10, 8, 10, 11,    12, 13, 14, 12, 14, 15,
        16, 17, 18, 16, 18, 19, 20, 21, 22, 20, 22, 23,
    };
    p.indices.assign(I, I + 36);
    p.material = 0;
    m->primitives.push_back(std::move(p));
    m->meshes.push_back(GltfMeshDef{{0}});
    GltfMaterial mat;
    mat.baseColor = {1, 1, 1, 1};
    m->materials.push_back(mat);
    GltfNode node;
    node.name = "cube";
    node.mesh = 0;
    m->nodes.push_back(node);
    m->sceneRoots.push_back(0);
    m->loaded = true;
    m->sourceName = "__cube__";
    cube = m;
    return cube;
}

int Engine::createBoxActor(const std::string& name, std::string& err) {
    std::shared_ptr<GltfModel> model;
    auto it = cache_.find("__cube__");
    if (it != cache_.end()) {
        model = it->second;
    } else {
        model = buildCubeModel();
        cache_["__cube__"] = model;
    }

    auto inst = std::make_unique<ActorInstance>();
    inst->id = nextId_++;
    inst->name = name.empty() ? "box" : name;
    inst->model = model;
    inst->nodes = model->nodes;
    inst->parents.resize(model->nodes.size());
    for (size_t i = 0; i < model->nodes.size(); i++) inst->parents[i] = model->nodes[i].parent;
    inst->world.resize(model->nodes.size());
    inst->worldQuat.resize(model->nodes.size());
    inst->animator.init(model.get());
    inst->animator.captureRest(inst->nodes);
    inst->refreshWorld();
    inst->computeBounds();
    int id = inst->id;
    actors_.push_back(std::move(inst));
    (void)err;
    return id;
}

int Engine::createActor(const std::string& assetPath, const uint8_t* data, size_t size,
                        const std::string& name, std::string& err) {
    std::shared_ptr<GltfModel> model;
    auto it = cache_.find(assetPath);
    if (it != cache_.end()) {
        model = it->second;
    } else {
        model = std::make_shared<GltfModel>();
        if (!loadGlb(data, size, *model)) {
            err = model->error.empty() ? "load failed" : model->error;
            return -1;
        }
        model->sourceName = name;
        cache_[assetPath] = model;
    }

    auto inst = std::make_unique<ActorInstance>();
    inst->id = nextId_++;
    inst->name = name.empty() ? assetPath : name;
    inst->model = model;
    inst->nodes = model->nodes;  // copy rest pose
    inst->parents.resize(model->nodes.size());
    for (size_t i = 0; i < model->nodes.size(); i++) inst->parents[i] = model->nodes[i].parent;
    inst->world.resize(model->nodes.size());
    inst->worldQuat.resize(model->nodes.size());
    inst->animator.init(model.get());
    inst->animator.captureRest(inst->nodes);
    inst->refreshWorld();
    detectMajorJoints(*model, inst->majorJoints, inst->majorKeys);
    inst->ikChains = detectIkChains(*model, inst->parents);
    for (auto& c : inst->ikChains) {
        c.target = inst->world[c.endNode].transformPoint({0, 0, 0});
        c.enabled = false;
    }
    inst->computeBounds();

    // auto frame camera for large assets (places/cities)
    if (inst->bounds.valid()) {
        Vec3 sz = inst->bounds.size();
        float maxDim = fmaxf(sz.x, fmaxf(sz.y, sz.z));
        if (maxDim > camera.distance * 2.5f) camera.frame(inst->bounds);
    }

    int id = inst->id;
    actors_.push_back(std::move(inst));
    return id;
}

bool Engine::removeActor(int id) {
    physics.clearSprings(id);
    physics.removeRagdoll(id);
    for (size_t i = 0; i < actors_.size(); i++) {
        if (actors_[i]->id == id) {
            actors_.erase(actors_.begin() + i);
            return true;
        }
    }
    return false;
}

ActorInstance* Engine::actor(int id) {
    for (auto& a : actors_) {
        if (a->id == id) return a.get();
    }
    return nullptr;
}

void Engine::update(float dt) {
    for (auto& a : actors_) {
        // 1) animation pose
        if (!a->ragdollPausedAnim) {
            a->animator.update(dt);
            a->animator.apply(a->nodes);
        }
        // 2) world matrices (bind skeleton to root)
        a->refreshWorld();
        // 3) physics (springs + ragdoll) modifies bone rotations
        physics.update(dt, a->nodes, a->world, a->worldQuat, a->parents, a->id);
        a->refreshWorld();
        // 4) IK chains
        for (auto& c : a->ikChains) {
            if (c.enabled) {
                solveTwoBoneIk(a->nodes, a->world, a->worldQuat, a->parents, c);
                a->refreshWorld();
            }
        }
    }
}

bool Engine::playClip(int id, const std::string& clip, float fade, float speed, bool loop) {
    ActorInstance* a = actor(id);
    if (!a) return false;
    a->animator.play(clip, fade, speed, loop);
    return true;
}

bool Engine::stopClip(int id, float fade) {
    ActorInstance* a = actor(id);
    if (!a) return false;
    a->animator.stop(fade);
    return true;
}

void Engine::setTimeScale(int id, float t) {
    ActorInstance* a = actor(id);
    if (a) a->animator.setTimeScale(t);
}

std::string Engine::actorInfoJson(int id) const {
    const ActorInstance* a = nullptr;
    for (const auto& x : actors_) {
        if (x->id == id) { a = x.get(); break; }
    }
    if (!a) return "{}";
    std::ostringstream os;
    os << "{\"id\":" << a->id << ",\"name\":\"" << jsonEscape(a->name) << "\",";
    os << "\"clips\":[";
    auto names = a->animator.clipNames();
    for (size_t i = 0; i < names.size(); i++) {
        if (i) os << ",";
        os << "\"" << jsonEscape(names[i]) << "\"";
    }
    os << "],\"bones\":[";
    int boneIdx = 0;
    for (size_t i = 0; i < a->nodes.size(); i++) {
        if (a->model->nodes[i].skin < 0 && a->nodes[i].children.empty() && a->nodes[i].mesh < 0) {
            // still include leaf joints (bone ends) — include every node that is part of a skin
        }
        bool isJoint = false;
        for (const auto& sk : a->model->skins) {
            for (int j : sk.joints) {
                if (j == (int)i) { isJoint = true; break; }
            }
            if (isJoint) break;
        }
        if (!isJoint) continue;
        if (boneIdx++) os << ",";
        os << "{\"i\":" << i << ",\"name\":\"" << jsonEscape(a->nodes[i].name) << "\"}";
    }
    os << "],\"ik\":[";
    for (size_t i = 0; i < a->ikChains.size(); i++) {
        if (i) os << ",";
        os << "{\"id\":\"" << jsonEscape(a->ikChains[i].id) << "\",\"label\":\""
           << jsonEscape(a->ikChains[i].label) << "\"}";
    }
    os << "],\"current\":\"" << jsonEscape(a->animator.currentClip()) << "\"}";
    return os.str();
}

std::string Engine::sceneJson() const {
    std::ostringstream os;
    os << "{\"actors\":[";
    for (size_t i = 0; i < actors_.size(); i++) {
        if (i) os << ",";
        os << "{\"id\":" << actors_[i]->id << ",\"name\":\"" << jsonEscape(actors_[i]->name)
           << "\",\"clips\":" << (int)actors_[i]->animator.clipNames().size()
           << ",\"bones\":" << (int)actors_[i]->model->skins.size() << "}";
    }
    os << "],\"clips\":[";
    // clip names of the first actor for convenience
    if (!actors_.empty()) {
        auto names = actors_[0]->animator.clipNames();
        for (size_t i = 0; i < names.size(); i++) {
            if (i) os << ",";
            os << "\"" << jsonEscape(names[i]) << "\"";
        }
    }
    os << "]}";
    return os.str();
}

bool Engine::enableIk(int id, const std::string& chainId, Vec3 target) {
    ActorInstance* a = actor(id);
    if (!a) return false;
    for (auto& c : a->ikChains) {
        if (c.id == chainId) {
            c.enabled = true;
            c.target = target;
            return true;
        }
    }
    return false;
}

bool Engine::moveIkTarget(int id, const std::string& chainId, Vec3 target) {
    return enableIk(id, chainId, target);
}

bool Engine::disableIk(int id, const std::string& chainId) {
    ActorInstance* a = actor(id);
    if (!a) return false;
    for (auto& c : a->ikChains) {
        if (c.id == chainId) {
            c.enabled = false;
            return true;
        }
    }
    return false;
}

bool Engine::addSpringChain(int id, int boneNode, int depth) {
    ActorInstance* a = actor(id);
    if (!a || boneNode < 0 || boneNode >= (int)a->nodes.size()) return false;
    std::vector<int> chain;
    int cur = boneNode;
    chain.push_back(cur);
    for (int i = 0; i < depth && (int)chain.size() < 10; i++) {
        int next = -1;
        for (int c : a->nodes[cur].children) {
            if (c >= 0 && c < (int)a->nodes.size()) { next = c; break; }
        }
        if (next < 0) break;
        chain.push_back(next);
        cur = next;
    }
    if (chain.size() < 2) return false;
    a->refreshWorld();
    physics.addSpringChain(id, chain, a->nodes, a->world);
    return true;
}

bool Engine::toggleRagdoll(int id) {
    ActorInstance* a = actor(id);
    if (!a) return false;
    a->refreshWorld();
    bool on = physics.toggleRagdoll(id, a->nodes, a->world, a->majorJoints, a->majorKeys);
    a->ragdollPausedAnim = on;
    if (!on) {
        // restore rest pose + resume animation from clip start
        a->animator.captureRest(a->nodes);
        a->refreshWorld();
    }
    return on;
}

int Engine::pickActor(const Vec3& rayOrigin, const Vec3& rayDir) const {
    int best = -1;
    float bestT = 1e9f;
    for (const auto& a : actors_) {
        Bounds b = a->bounds;
        if (!b.valid()) continue;
        // slab test
        Vec3 inv{1.0f / (rayDir.x != 0 ? rayDir.x : 1e-8f),
                 1.0f / (rayDir.y != 0 ? rayDir.y : 1e-8f),
                 1.0f / (rayDir.z != 0 ? rayDir.z : 1e-8f)};
        float t0 = (b.minP.x - rayOrigin.x) * inv.x, t1 = (b.maxP.x - rayOrigin.x) * inv.x;
        float tmin = fminf(t0, t1), tmax = fmaxf(t0, t1);
        t0 = (b.minP.y - rayOrigin.y) * inv.y; t1 = (b.maxP.y - rayOrigin.y) * inv.y;
        tmin = fmaxf(tmin, fminf(t0, t1)); tmax = fminf(tmax, fmaxf(t0, t1));
        t0 = (b.minP.z - rayOrigin.z) * inv.z; t1 = (b.maxP.z - rayOrigin.z) * inv.z;
        tmin = fmaxf(tmin, fminf(t0, t1)); tmax = fminf(tmax, fmaxf(t0, t1));
        if (tmax >= fmaxf(tmin, 0.0f) && tmin < bestT) {
            bestT = tmin;
            best = a->id;
        }
    }
    return best;
}

void Engine::setSkeletonAll(bool v) {
    for (auto& a : actors_) a->skeletonVisible = v;
}
void Engine::setJointsAll(bool v) {
    for (auto& a : actors_) a->jointsVisible = v;
}

} // namespace rakan
