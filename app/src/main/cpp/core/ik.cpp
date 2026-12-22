// ik.cpp — analytic two-bone IK implementation
#include "ik.h"

#include <cctype>
#include <cmath>

namespace rakan {
namespace {

std::string lower(const std::string& s) {
    std::string o = s;
    for (auto& c : o) c = (char)tolower((unsigned char)c);
    return o;
}

bool contains(const std::string& hay, const std::string& needle) {
    return hay.find(needle) != std::string::npos;
}

int findNode(const GltfModel& model, const std::vector<std::string>& anyOf) {
    int best = -1;
    size_t bestLen = (size_t)-1;
    for (size_t i = 0; i < model.nodes.size(); i++) {
        std::string n = lower(model.nodes[i].name);
        for (const auto& k : anyOf) {
            if (contains(n, k) && n.size() < bestLen) {
                best = (int)i;
                bestLen = n.size();
            }
        }
    }
    return best;
}

} // namespace

void refreshWorldAll(std::vector<GltfNode>& nodes, const std::vector<int>& parents,
                     std::vector<Mat4>& world, std::vector<Quat>& worldQuat) {
    const size_t n = nodes.size();
    // topological (parent-first) traversal — glTF node arrays may be in ANY order
    std::vector<std::vector<int>> children(n);
    std::vector<int> stack;
    for (size_t i = 0; i < n; i++) {
        if (parents[i] >= 0 && (size_t)parents[i] < n) children[parents[i]].push_back((int)i);
        else stack.push_back((int)i);
    }
    std::vector<Quat> tmpQuat = worldQuat;  // write into copy? no — write live but parent-first so safe
    while (!stack.empty()) {
        int i = stack.back();
        stack.pop_back();
        Mat4 local = nodes[i].local();
        world[i] = parents[i] >= 0 ? world[parents[i]] * local : local;
        worldQuat[i] = parents[i] >= 0
                           ? (worldQuat[parents[i]] * nodes[i].rotation).normalized()
                           : nodes[i].rotation.normalized();
        for (int c : children[i]) stack.push_back(c);
    }
    (void)tmpQuat;
}

void aimNodeWorld(std::vector<GltfNode>& nodes, std::vector<Quat>& worldQuat,
                  const std::vector<int>& parents, int node,
                  const Vec3& curDir, const Vec3& desiredDir) {
    if (node < 0) return;
    if (curDir.lengthSq() < 1e-10f || desiredDir.lengthSq() < 1e-10f) return;
    Vec3 a = curDir.normalized();
    Vec3 b = desiredDir.normalized();
    if (a.dot(b) > 0.99999f) return;

    Quat delta = Quat::fromTo(a, b);          // world-space rotation delta
    Quat qNewWorld = (delta * worldQuat[node]).normalized();

    if (parents[node] >= 0) {
        nodes[node].rotation = (worldQuat[parents[node]].conjugate() * qNewWorld).normalized();
    } else {
        nodes[node].rotation = qNewWorld;
    }
}

void solveTwoBoneIk(std::vector<GltfNode>& nodes, std::vector<Mat4>& world,
                    std::vector<Quat>& worldQuat,
                    const std::vector<int>& parents, const IkChain& chain) {
    if (chain.rootNode < 0 || chain.midNode < 0 || chain.endNode < 0) return;
    refreshWorldAll(nodes, parents, world, worldQuat);

    Vec3 A = world[chain.rootNode].transformPoint({0, 0, 0});
    Vec3 B = world[chain.midNode].transformPoint({0, 0, 0});
    Vec3 C = world[chain.endNode].transformPoint({0, 0, 0});
    Vec3 T = chain.target;

    float l1 = A.distance(B);
    float l2 = B.distance(C);
    if (l1 < 1e-5f || l2 < 1e-5f) return;

    float dMax = (l1 + l2) * 0.9999f;
    float dMin = fabsf(l1 - l2) + 1e-4f;
    Vec3 at = T - A;
    float d = clampf(at.length(), dMin, dMax);
    Vec3 dirAT = at.normalized();

    // elbow position on the circle around axis dirAT
    float x = (d * d + l1 * l1 - l2 * l2) / (2 * d);
    float hSq = fmaxf(l1 * l1 - x * x, 0.0f);
    float h = sqrtf(hSq);

    Vec3 up = (B - A).normalized();
    Vec3 perp = up - dirAT * up.dot(dirAT);
    if (perp.lengthSq() < 1e-8f) {
        perp = chain.pole - dirAT * chain.pole.dot(dirAT);
    }
    if (perp.lengthSq() < 1e-8f) {
        Vec3 fallback{0, 1, 0};
        perp = fallback - dirAT * fallback.dot(dirAT);
    }
    perp = perp.normalized();

    Vec3 E = A + dirAT * x + perp * h;

    // 1) root: aim B toward E
    {
        Vec3 cur = B - A;
        Vec3 want = E - A;
        Quat before = nodes[chain.rootNode].rotation;
        aimNodeWorld(nodes, worldQuat, parents, chain.rootNode, cur, want);
        if (chain.strength < 0.999f) {
            nodes[chain.rootNode].rotation =
                Quat::slerp(before, nodes[chain.rootNode].rotation, chain.strength);
        }
        refreshWorldAll(nodes, parents, world, worldQuat);
    }
    // 2) mid: aim C toward T
    {
        Vec3 B2 = world[chain.midNode].transformPoint({0, 0, 0});
        Vec3 C2 = world[chain.endNode].transformPoint({0, 0, 0});
        Vec3 cur = C2 - B2;
        Vec3 want = T - B2;
        Quat before = nodes[chain.midNode].rotation;
        aimNodeWorld(nodes, worldQuat, parents, chain.midNode, cur, want);
        if (chain.strength < 0.999f) {
            nodes[chain.midNode].rotation =
                Quat::slerp(before, nodes[chain.midNode].rotation, chain.strength);
        }
        refreshWorldAll(nodes, parents, world, worldQuat);
    }
}

std::vector<IkChain> detectIkChains(const GltfModel& model, const std::vector<int>& parents) {
    (void)parents;
    std::vector<IkChain> chains;
    struct Spec {
        const char* id;
        const char* label;
        std::vector<std::string> root, mid, end;
    };
    std::vector<Spec> specs = {
        {"arm-l", "الذراع الأيسر",
         {"leftarm", "upperarm_l", "l_upperarm", "arm_l", "left_upper_arm"},
         {"leftforearm", "forearm_l", "l_forearm", "left_lower_arm"},
         {"lefthand", "hand_l", "l_hand", "left_hand"}},
        {"arm-r", "الذراع الأيمن",
         {"rightarm", "upperarm_r", "r_upperarm", "arm_r", "right_upper_arm"},
         {"rightforearm", "forearm_r", "r_forearm", "right_lower_arm"},
         {"righthand", "hand_r", "r_hand", "right_hand"}},
        {"leg-l", "الساق اليسرى",
         {"leftupleg", "upleg_l", "l_upleg", "leftthigh", "thigh_l", "left_upper_leg", "leg_l", "leftleg"},
         {"leftleg", "leftshin", "shin_l", "calf_l", "l_calf", "left_lower_leg", "knee_l", "leftknee"},
         {"leftfoot", "foot_l", "l_foot", "left_foot"}},
        {"leg-r", "الساق اليمنى",
         {"rightupleg", "upleg_r", "r_upleg", "rightthigh", "thigh_r", "right_upper_leg", "leg_r", "rightleg"},
         {"rightleg", "rightshin", "shin_r", "calf_r", "r_calf", "right_lower_leg", "knee_r", "rightknee"},
         {"rightfoot", "foot_r", "r_foot", "right_foot"}},
    };
    for (const auto& s : specs) {
        int r = findNode(model, s.root);
        int m = findNode(model, s.mid);
        int e = findNode(model, s.end);
        if (r >= 0 && m >= 0 && e >= 0 && r != m && m != e) {
            IkChain c;
            c.id = s.id;
            c.label = s.label;
            c.rootNode = r;
            c.midNode = m;
            c.endNode = e;
            chains.push_back(c);
        }
    }
    return chains;
}

} // namespace rakan
