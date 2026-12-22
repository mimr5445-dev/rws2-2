// animator.cpp — clip sampling and crossfade blending
#include "animator.h"

#include <algorithm>
#include <cmath>

namespace rakan {

void Animator::init(const GltfModel* model) {
    model_ = model;
    clipByName_.clear();
    if (!model_) return;
    for (size_t i = 0; i < model_->animations.size(); i++) {
        clipByName_[model_->animations[i].name] = (int)i;
    }
    currentNodeCount_ = (int)model_->nodes.size();
    poseA_.init(model_->nodes.size());
    poseB_.init(model_->nodes.size());
    actions_[0] = AnimAction{};
    actions_[1] = AnimAction{};
}

std::vector<std::string> Animator::clipNames() const {
    std::vector<std::string> names;
    if (!model_) return names;
    for (const auto& a : model_->animations) names.push_back(a.name);
    return names;
}

float Animator::clipDuration(const std::string& name) const {
    auto it = clipByName_.find(name);
    if (it == clipByName_.end() || !model_) return 0;
    return model_->animations[it->second].duration;
}

void Animator::play(const std::string& clipName, float fadeSeconds, float speed, bool loop) {
    auto it = clipByName_.find(clipName);
    if (it == clipByName_.end() || !model_) return;
    int clipIdx = it->second;

    AnimAction next;
    next.clipIndex = clipIdx;
    next.timeScale = speed;
    next.loop = loop;
    next.time = 0;
    next.weight = 1;
    next.active = true;

    if (fadeSeconds > 0.001f && actions_[1].active) {
        actions_[0] = actions_[1];
        actions_[0].weight = 1;
        actions_[1] = next;
        fadeTotal_ = fadeSeconds;
        fadeTime_ = 0;
    } else {
        actions_[0] = AnimAction{};
        actions_[1] = next;
        fadeTotal_ = 0;
        fadeTime_ = 0;
    }
    currentClipName_ = clipName;
}

void Animator::stop(float fadeSeconds) {
    if (fadeSeconds > 0.001f && actions_[1].active) {
        actions_[0] = actions_[1];
        actions_[1] = AnimAction{};
        fadeTotal_ = fadeSeconds;
        fadeTime_ = 0;
    } else {
        actions_[0] = AnimAction{};
        actions_[1] = AnimAction{};
    }
    currentClipName_.clear();
}

void Animator::setTimeScale(float t) {
    globalTimeScale_ = t;
}

void Animator::seek(float seconds) {
    // scrub the current (incoming) action to an absolute clip time
    AnimAction& a = actions_[1];
    if (!a.active && actions_[0].active) {
        // promote outgoing action to current
        actions_[1] = actions_[0];
        actions_[0] = AnimAction{};
        fadeTotal_ = fadeTime_ = 0;
    }
    if (actions_[1].active && model_) {
        const GltfAnimation& clip = model_->animations[actions_[1].clipIndex];
        float t = seconds;
        if (clip.duration > 0) {
            t = fmodf(t, clip.duration);
            if (t < 0) t += clip.duration;
        } else {
            t = 0;
        }
        actions_[1].time = t;
        actions_[1].paused = true;
    }
}

float Animator::time() const {
    if (actions_[1].active) return actions_[1].time;
    if (actions_[0].active) return actions_[0].time;
    return 0;
}

void Animator::update(float dt) {
    if (paused_ || !model_) return;
    float step = dt * globalTimeScale_;

    for (auto& a : actions_) {
        if (!a.active || a.paused) continue;
        const GltfAnimation& clip = model_->animations[a.clipIndex];
        a.time += step * a.timeScale;
        if (clip.duration > 0) {
            if (a.loop) {
                a.time = fmodf(a.time, clip.duration);
                if (a.time < 0) a.time += clip.duration;
            } else if (a.time >= clip.duration) {
                a.time = clip.duration;
                // keep last frame until replaced
            }
        }
    }
    if (fadeTotal_ > 0) {
        fadeTime_ += dt;
        if (fadeTime_ >= fadeTotal_) {
            fadeTotal_ = 0;
            actions_[0] = AnimAction{};
        }
    }
}

void Animator::sampleClip(int clipIndex, float t, PoseBuffer& out, bool& anyRigid) const {
    out.reset();
    anyRigid = false;
    if (!model_ || clipIndex < 0 || clipIndex >= (int)model_->animations.size()) return;
    const GltfAnimation& clip = model_->animations[clipIndex];

    for (const auto& ch : clip.channels) {
        if (ch.node < 0 || ch.node >= (int)out.nodes.size()) continue;
        if (ch.sampler < 0 || ch.sampler >= (int)clip.samplers.size()) continue;
        const GltfAnimSampler& s = clip.samplers[ch.sampler];
        if (s.times.empty() || s.values.empty() || s.stride < 1) continue;

        // find key interval (binary search)
        float tt = t;
        if (tt <= s.times.front()) {
            tt = s.times.front();
        } else if (tt >= s.times.back()) {
            tt = s.times.back();
        }
        size_t hi = std::upper_bound(s.times.begin(), s.times.end(), tt) - s.times.begin();
        if (hi == 0) hi = 1;
        if (hi >= s.times.size()) hi = s.times.size() - 1;
        size_t lo = hi - 1;
        float t0 = s.times[lo], t1 = s.times[hi];
        float alpha = (t1 > t0) ? (tt - t0) / (t1 - t0) : 0.0f;
        if (s.step) alpha = 0.0f;

        auto valueAt = [&](size_t key, int c) -> float {
            size_t idx = key * (size_t)s.stride + (size_t)c;
            return idx < s.values.size() ? s.values[idx] : 0.0f;
        };

        NodePose& np = out.nodes[ch.node];
        anyRigid = true;
        if (ch.path == 0) {  // translation
            Vec3 a{valueAt(lo, 0), valueAt(lo, 1), valueAt(lo, 2)};
            Vec3 b{valueAt(hi, 0), valueAt(hi, 1), valueAt(hi, 2)};
            np.translation = a.lerp(b, alpha);
            np.hasT = true;
        } else if (ch.path == 1) {  // rotation
            Quat a{valueAt(lo, 0), valueAt(lo, 1), valueAt(lo, 2), valueAt(lo, 3)};
            Quat b{valueAt(hi, 0), valueAt(hi, 1), valueAt(hi, 2), valueAt(hi, 3)};
            np.rotation = Quat::slerp(a.normalized(), b.normalized(), alpha);
            np.hasR = true;
        } else if (ch.path == 2) {  // scale
            Vec3 a{valueAt(lo, 0), valueAt(lo, 1), valueAt(lo, 2)};
            Vec3 b{valueAt(hi, 0), valueAt(hi, 1), valueAt(hi, 2)};
            np.scale = a.lerp(b, alpha);
            np.hasS = true;
        }
    }
}

void Animator::captureRest(const std::vector<GltfNode>& nodes) {
    rest_.resize(nodes.size());
    for (size_t i = 0; i < nodes.size(); i++) {
        rest_[i].translation = nodes[i].translation;
        rest_[i].rotation = nodes[i].rotation;
        rest_[i].scale = nodes[i].scale;
        rest_[i].hasT = rest_[i].hasR = rest_[i].hasS = true;
    }
}

void Animator::apply(std::vector<GltfNode>& nodes) {
    if (!model_ || nodes.size() != (size_t)currentNodeCount_) return;

    float w = 1.0f;
    if (fadeTotal_ > 0) {
        w = clampf(fadeTime_ / fadeTotal_, 0.0f, 1.0f);
        w = w * w * (3.0f - 2.0f * w);  // smoothstep
    }
    const bool aActive = actions_[0].active && fadeTotal_ > 0;
    const bool bActive = actions_[1].active;

    if (!aActive && !bActive) return;

    // sample active clips into buffers (rest pose is the base for missing channels)
    if (aActive) {
        bool dummy = false;
        sampleClip(actions_[0].clipIndex, actions_[0].time, poseA_, dummy);
    }
    if (bActive) {
        bool dummy = false;
        sampleClip(actions_[1].clipIndex, actions_[1].time, poseB_, dummy);
    }

    for (size_t i = 0; i < nodes.size(); i++) {
        GltfNode& n = nodes[i];
        const NodePose& rest = rest_[i];
        Vec3 baseT = rest.hasT ? rest.translation : n.translation;
        Quat baseR = rest.hasR ? rest.rotation : n.rotation;
        Vec3 baseS = rest.hasS ? rest.scale : n.scale;

        Vec3 resultT = baseT;
        Quat resultR = baseR;
        Vec3 resultS = baseS;

        if (aActive && bActive) {
            const NodePose& pa = poseA_.nodes[i];
            const NodePose& pb = poseB_.nodes[i];
            Vec3 ta = pa.hasT ? pa.translation : baseT;
            Quat ra = pa.hasR ? pa.rotation : baseR;
            Vec3 sa = pa.hasS ? pa.scale : baseS;
            Vec3 tb = pb.hasT ? pb.translation : baseT;
            Quat rb = pb.hasR ? pb.rotation : baseR;
            Vec3 sb = pb.hasS ? pb.scale : baseS;
            resultT = ta.lerp(tb, w);
            resultR = Quat::slerp(ra, rb, w);
            resultS = sa.lerp(sb, w);
        } else if (bActive) {
            const NodePose& pb = poseB_.nodes[i];
            if (pb.hasT) resultT = pb.translation;
            if (pb.hasR) resultR = pb.rotation;
            if (pb.hasS) resultS = pb.scale;
        } else {
            const NodePose& pa = poseA_.nodes[i];
            if (pa.hasT) resultT = pa.translation;
            if (pa.hasR) resultR = pa.rotation;
            if (pa.hasS) resultS = pa.scale;
        }
        n.translation = resultT;
        n.rotation = resultR;
        n.scale = resultS;
    }
}

} // namespace rakan
