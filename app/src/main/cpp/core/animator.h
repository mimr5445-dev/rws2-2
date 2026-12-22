// animator.h — skeletal animation runtime: clips, sampling, crossfade
#pragma once
#include <map>
#include <string>
#include <vector>

#include "glb_loader.h"

namespace rakan {

// Per-node animated TRS (local space)
struct NodePose {
    Vec3 translation{0, 0, 0};
    Quat rotation;
    Vec3 scale{1, 1, 1};
    bool hasT = false, hasR = false, hasS = false;
};

// One playing action
struct AnimAction {
    int clipIndex = -1;
    float time = 0;
    float timeScale = 1;
    float weight = 1;
    bool loop = true;
    bool paused = false;
    bool active = false;
};

// Sampled pose per node for blending
struct PoseBuffer {
    std::vector<NodePose> nodes;  // indexed by node
    void init(size_t n) {
        nodes.assign(n, NodePose{});
    }
    void reset() {
        for (auto& p : nodes) p = NodePose{};
    }
};

class Animator {
public:
    void init(const GltfModel* model);
    void setModel(const GltfModel* model) { init(model); }

    // play clip by name with crossfade from current
    void play(const std::string& clipName, float fadeSeconds, float speed, bool loop);
    void stop(float fadeSeconds);
    void update(float dt);

    // blend result applied to model nodes (called by engine after update())
    // samples active clips into internal buffers, then blends onto `nodes`
    void apply(std::vector<GltfNode>& nodes);
    // snapshot the rest (bind) pose from instance nodes — call once at creation
    void captureRest(const std::vector<GltfNode>& nodes);

    const std::string& currentClip() const { return currentClipName_; }
    bool playing() const { return actions_[0].active || actions_[1].active; }
    void setTimeScale(float t);
    float timeScale() const { return globalTimeScale_; }
    void setPaused(bool p) { paused_ = p; }
    bool paused() const { return paused_; }
    // scrub to an absolute time inside the current clip (does not play)
    void seek(float seconds);
    float time() const;
    std::vector<std::string> clipNames() const;

    float clipDuration(const std::string& name) const;

private:
    void sampleClip(int clipIndex, float t, PoseBuffer& out, bool& anyRigid) const;

    const GltfModel* model_ = nullptr;
    std::map<std::string, int> clipByName_;
    AnimAction actions_[2];        // [0] = outgoing, [1] = incoming/current
    float fadeTime_ = 0;
    float fadeTotal_ = 0;
    std::string currentClipName_;
    float globalTimeScale_ = 1;
    bool paused_ = false;
    PoseBuffer poseA_, poseB_;
    std::vector<NodePose> rest_;
    int currentNodeCount_ = 0;
};

} // namespace rakan
