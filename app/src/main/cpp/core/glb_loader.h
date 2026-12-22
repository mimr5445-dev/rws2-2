// glb_loader.h — glTF 2.0 (GLB) subset loader: skinned meshes, animations, textures, Draco
#pragma once
#include <cstdint>
#include <string>
#include <vector>

#include "rakan_math.h"

namespace rakan {

struct GltfPrimitive {
    std::vector<float> positions;  // xyz * vertexCount
    std::vector<float> normals;    // xyz * vertexCount (may be empty)
    std::vector<float> uvs;        // uv * vertexCount (may be empty)
    std::vector<float> joints;     // 4 * vertexCount (may be empty)
    std::vector<float> weights;    // 4 * vertexCount (may be empty)
    std::vector<uint32_t> indices;
    int material = -1;
    int vertexCount = 0;
};

struct GltfMaterial {
    Vec4 baseColor{1, 1, 1, 1};
    int texture = -1;
    bool doubleSided = false;
};

struct GltfTexture {
    int width = 0, height = 0;
    std::vector<uint8_t> rgba;  // RGBA8 decoded pixels (empty when format unsupported)
    bool valid() const { return !rgba.empty(); }
};

struct GltfNode {
    std::string name;
    int parent = -1;
    std::vector<int> children;
    Vec3 translation{0, 0, 0};
    Quat rotation;               // identity by default
    Vec3 scale{1, 1, 1};
    int mesh = -1;
    int skin = -1;
    Mat4 local() const { return Mat4::trs(translation, rotation, scale); }
};

struct GltfMeshDef {
    std::vector<int> primitives;  // indices into GltfModel::primitives
};

struct GltfSkin {
    std::vector<int> joints;           // node indices (palette order)
    std::vector<Mat4> inverseBind;    // per joint
};

struct GltfAnimSampler {
    std::vector<float> times;
    std::vector<float> values;  // stride floats per key
    int stride = 3;
    bool step = false;
};

struct GltfAnimChannel {
    int sampler = 0;
    int node = -1;
    int path = 0;  // 0=translation 1=rotation 2=scale
};

struct GltfAnimation {
    std::string name;
    std::vector<GltfAnimChannel> channels;
    std::vector<GltfAnimSampler> samplers;
    float duration = 0;
};

struct GltfModel {
    std::vector<GltfNode> nodes;
    std::vector<int> sceneRoots;
    std::vector<GltfMeshDef> meshes;
    std::vector<GltfPrimitive> primitives;
    std::vector<GltfMaterial> materials;
    std::vector<GltfTexture> textures;
    std::vector<GltfSkin> skins;
    std::vector<GltfAnimation> animations;

    bool loaded = false;
    std::string error;
    std::string sourceName;

    // world-space bounds of bind pose (computed after load)
    Bounds bounds;
};

// Parse a GLB buffer (self-contained .glb file bytes).
bool loadGlb(const uint8_t* data, size_t size, GltfModel& out);
bool loadGlbFile(const std::string& path, GltfModel& out);

} // namespace rakan
