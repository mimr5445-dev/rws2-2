// ik.h — analytic two-bone IK and bone aiming (smart bones)
#pragma once
#include <string>
#include <vector>

#include "glb_loader.h"

namespace rakan {

struct IkChain {
    std::string id;
    std::string label;
    int rootNode = -1;
    int midNode = -1;
    int endNode = -1;
    Vec3 target{0, 0, 0};
    Vec3 pole{0, 0, 1};
    float strength = 1;
    bool enabled = true;
};

// rotate node world orientation so `curDir` maps to `desiredDir` (world space).
// worldQuat must be up to date; node local rotation is modified.
void aimNodeWorld(std::vector<GltfNode>& nodes, std::vector<Quat>& worldQuat,
                  const std::vector<int>& parents, int node,
                  const Vec3& curDir, const Vec3& desiredDir);

// solve one chain against its target; updates node rotations, worldQuat and world matrices
void solveTwoBoneIk(std::vector<GltfNode>& nodes, std::vector<Mat4>& world,
                    std::vector<Quat>& worldQuat,
                    const std::vector<int>& parents, const IkChain& chain);

// auto-detect arm/leg chains from bone names (mixamo + common rigs)
std::vector<IkChain> detectIkChains(const GltfModel& model, const std::vector<int>& parents);

// recompute world matrices + world quaternions (shared by ik & physics)
void refreshWorldAll(std::vector<GltfNode>& nodes, const std::vector<int>& parents,
                     std::vector<Mat4>& world, std::vector<Quat>& worldQuat);

} // namespace rakan
