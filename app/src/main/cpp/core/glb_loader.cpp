// glb_loader.cpp — GLB/glTF subset loader implementation
#include "glb_loader.h"

#include <algorithm>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <functional>
#include <memory>

#include "mini_json.h"

#define STB_IMAGE_IMPLEMENTATION
#include "../third_party/stb_image.h"

#ifdef RAKAN_HAS_DRACO
#include "draco/compression/decode.h"
#include "draco/core/decoder_buffer.h"
#include "draco/mesh/mesh.h"
#include "draco/point_cloud/point_cloud.h"
#endif

namespace rakan {
namespace {

constexpr uint32_t GLB_MAGIC = 0x46546C67;
constexpr uint32_t CHUNK_JSON = 0x4E4F534A;
constexpr uint32_t CHUNK_BIN = 0x004E4942;

int typeComponents(const std::string& t) {
    if (t == "SCALAR") return 1;
    if (t == "VEC2") return 2;
    if (t == "VEC3") return 3;
    if (t == "VEC4") return 4;
    if (t == "MAT2") return 4;
    if (t == "MAT3") return 9;
    if (t == "MAT4") return 16;
    return 1;
}

int componentSize(int componentType) {
    switch (componentType) {
        case 5120: case 5121: return 1;
        case 5122: case 5123: return 2;
        case 5125: case 5126: return 4;
        default: return 4;
    }
}

struct AccessorView {
    const uint8_t* data = nullptr;
    int count = 0;
    int comps = 0;
    int stride = 0;
    int componentType = 5126;
    bool normalized = false;

    bool valid() const { return data != nullptr && count > 0; }

    void readFloats(std::vector<float>& out) const {
        out.resize((size_t)count * comps);
        for (int i = 0; i < count; i++) {
            const uint8_t* p = data + (size_t)i * stride;
            for (int c = 0; c < comps; c++) {
                float v = 0;
                switch (componentType) {
                    case 5126: v = ((const float*)p)[c]; break;
                    case 5121: {
                        uint8_t x = p[c];
                        v = normalized ? x / 255.0f : (float)x;
                        break;
                    }
                    case 5123: {
                        uint16_t x = ((const uint16_t*)p)[c];
                        v = normalized ? x / 65535.0f : (float)x;
                        break;
                    }
                    case 5125: v = (float)((const uint32_t*)p)[c]; break;
                    case 5120: v = (float)((const int8_t*)p)[c]; break;
                    case 5122: v = (float)((const int16_t*)p)[c]; break;
                }
                out[(size_t)i * comps + c] = v;
            }
        }
    }
    void readIndices(std::vector<uint32_t>& out) const {
        out.resize(count);
        for (int i = 0; i < count; i++) {
            const uint8_t* p = data + (size_t)i * stride;
            switch (componentType) {
                case 5121: out[i] = p[0]; break;
                case 5123: out[i] = ((const uint16_t*)p)[0]; break;
                case 5125: out[i] = ((const uint32_t*)p)[0]; break;
                default: out[i] = 0;
            }
        }
    }
};

AccessorView makeView(const JsonValue& json, int accessorIndex, const uint8_t* bin, size_t binSize) {
    AccessorView v;
    const JsonValue& accessors = json.get("accessors");
    if (accessorIndex < 0 || accessorIndex >= (int)accessors.arr.size()) return v;
    const JsonValue& acc = accessors.arr[accessorIndex];
    v.count = acc.get("count").asInt();
    v.componentType = acc.get("componentType").asInt(5126);
    v.comps = typeComponents(acc.get("type").asString());
    v.normalized = acc.get("normalized").asBool(false);
    int bvIndex = acc.get("bufferView").asInt(-1);
    if (bvIndex < 0) return v;
    const JsonValue& views = json.get("bufferViews");
    if (bvIndex >= (int)views.arr.size()) return v;
    const JsonValue& bv = views.arr[bvIndex];
    size_t offset = (size_t)bv.get("byteOffset").asNumber(0) + (size_t)acc.get("byteOffset").asNumber(0);
    int declaredStride = bv.get("byteStride").asInt(0);
    v.stride = declaredStride > 0 ? declaredStride : componentSize(v.componentType) * v.comps;
    if (offset >= binSize) return v;
    v.data = bin + offset;
    return v;
}

bool decodeDraco(const uint8_t* data, size_t size,
                 const JsonValue& dracoExt,
                 const std::vector<std::string>& attrOrder,
                 GltfPrimitive& out) {
#ifdef RAKAN_HAS_DRACO
    draco::DecoderBuffer buffer;
    buffer.Init((const char*)data, size);
    draco::Decoder decoder;
    auto maybe = decoder.DecodeMeshFromBuffer(&buffer);
    if (!maybe.ok()) return false;
    std::unique_ptr<draco::Mesh> mesh = std::move(maybe).value();

    // helper: fetch attribute values by unique id
    auto fetchAttr = [&](int uniqueId, int wantComps, std::vector<float>& dst) -> bool {
        const draco::PointAttribute* attr = mesh->GetAttributeByUniqueId((uint32_t)uniqueId);
        if (!attr) return false;
        int comps = attr->num_components();
        dst.resize((size_t)mesh->num_points() * wantComps, 0.0f);
        std::vector<float> tmp(comps);
        for (draco::PointIndex pi(0); pi < mesh->num_points(); ++pi) {
            const draco::AttributeValueIndex ai = attr->mapped_index(pi);
            if (!attr->ConvertValue(ai, (int8_t)comps, tmp.data())) return false;
            for (int c = 0; c < wantComps && c < comps; c++) {
                dst[(size_t)pi.value() * wantComps + c] = tmp[c];
            }
        }
        return true;
    };

    const JsonValue& attrs = dracoExt.get("attributes");
    for (const std::string& semantic : attrOrder) {
        const JsonValue* idV = attrs.find(semantic);
        if (!idV) continue;
        int id = idV->asInt(-1);
        if (id < 0) continue;
        if (semantic == "POSITION") {
            if (!fetchAttr(id, 3, out.positions)) return false;
        } else if (semantic == "NORMAL") {
            if (!fetchAttr(id, 3, out.normals)) return false;
        } else if (semantic == "TEXCOORD_0") {
            if (!fetchAttr(id, 2, out.uvs)) return false;
        } else if (semantic == "JOINTS_0") {
            std::vector<float> tmp;
            if (!fetchAttr(id, 4, tmp)) return false;
            out.joints = tmp;
        } else if (semantic == "WEIGHTS_0") {
            if (!fetchAttr(id, 4, out.weights)) return false;
        }
    }
    out.vertexCount = (int)(out.positions.size() / 3);
    if (out.vertexCount == 0) return false;

    // indices
    int indicesId = dracoExt.get("indices").asInt(-1);
    out.indices.clear();
    if (indicesId >= 0) {
        const draco::PointAttribute* attr = mesh->GetAttributeByUniqueId((uint32_t)indicesId);
        if (attr) {
            out.indices.resize((size_t)mesh->num_faces() * 3);
            size_t k = 0;
            for (draco::FaceIndex fi(0); fi < mesh->num_faces(); ++fi) {
                const auto& face = mesh->face(fi);
                for (int j = 0; j < 3; j++) {
                    out.indices[k++] = (uint32_t)face[(size_t)j].value();
                }
            }
        }
    }
    if (out.indices.empty()) {
        out.indices.resize((size_t)out.vertexCount);
        for (uint32_t i = 0; i < (uint32_t)out.vertexCount; i++) out.indices[i] = i;
    }
    return true;
#else
    (void)data; (void)size; (void)dracoExt; (void)attrOrder; (void)out;
    return false;
#endif
}

void decomposeMatrix(const float* m, Vec3& t, Quat& r, Vec3& s) {
    t = {m[12], m[13], m[14]};
    Vec3 c0{m[0], m[1], m[2]}, c1{m[4], m[5], m[6]}, c2{m[8], m[9], m[10]};
    s = {c0.length(), c1.length(), c2.length()};
    if (s.x > 1e-8f) c0 = c0 * (1.0f / s.x);
    if (s.y > 1e-8f) c1 = c1 * (1.0f / s.y);
    if (s.z > 1e-8f) c2 = c2 * (1.0f / s.z);
    r = quatFromColumns(c0, c1, c2);
}

} // namespace

bool loadGlb(const uint8_t* data, size_t size, GltfModel& out) {
    out = GltfModel{};
    if (size < 20) {
        out.error = "file too small";
        return false;
    }
    const uint32_t* head = (const uint32_t*)data;
    if (head[0] != GLB_MAGIC) {
        out.error = "not a GLB file";
        return false;
    }
    // header: [0]=magic [1]=version [2]=totalLength
    // chunk0 header at offset 12: [3]=jsonLength [4]=chunkType(0x4E4F534A)
    size_t jsonLen = head[3];
    if (head[4] != CHUNK_JSON || 20 + jsonLen > size) {
        out.error = "corrupt GLB (json chunk)";
        return false;
    }
    std::string jsonText((const char*)(data + 20), jsonLen);
    JsonValue json;
    if (!jsonParse(jsonText, json)) {
        out.error = "JSON parse error";
        return false;
    }
    // chunk 1: BIN (optional) — header at 20 + jsonLen
    const uint8_t* bin = nullptr;
    size_t binSize = 0;
    if (20 + jsonLen + 8 <= size) {
        const uint32_t* chunkHead = (const uint32_t*)(data + 20 + jsonLen);
        binSize = chunkHead[0];
        bin = data + 20 + jsonLen + 8;
        if (20 + jsonLen + 8 + binSize > size) {
            binSize = size - (20 + jsonLen + 8);
        }
    }
    static const uint8_t kEmpty[1] = {0};
    if (!bin) { bin = kEmpty; binSize = 0; }

    // unsupported: EXT_meshopt_compression (compressed geometry)
    const JsonValue& extUsed = json.get("extensionsUsed");
    for (const auto& e : extUsed.arr) {
        if (e.asString() == "EXT_meshopt_compression") {
            out.error = "meshopt compression unsupported";
            return false;
        }
    }

    // ---------- textures & materials ----------
    const JsonValue& images = json.get("images");
    out.textures.resize(images.arr.size());
    for (size_t i = 0; i < images.arr.size(); i++) {
        const JsonValue& img = images.arr[i];
        std::string mime = img.get("mimeType").asString();
        int bv = img.get("bufferView").asInt(-1);
        if (bv < 0) continue;  // external uri — unsupported offline
        if (mime != "image/png" && mime != "image/jpeg" && mime != "image/jpg") continue;
        const JsonValue& views = json.get("bufferViews");
        if (bv >= (int)views.arr.size()) continue;
        size_t off = (size_t)views.arr[bv].get("byteOffset").asNumber(0);
        size_t len = (size_t)views.arr[bv].get("byteLength").asNumber(0);
        if (off + len > binSize) continue;
        int w = 0, h = 0, comp = 0;
        unsigned char* px = stbi_load_from_memory(bin + off, (int)len, &w, &h, &comp, 4);
        if (px) {
            out.textures[i].width = w;
            out.textures[i].height = h;
            out.textures[i].rgba.assign(px, px + (size_t)w * h * 4);
            stbi_image_free(px);
        }
    }
    // glTF "textures" map to images via source
    const JsonValue& textures = json.get("textures");
    std::vector<int> texToImage(textures.arr.size(), -1);
    for (size_t i = 0; i < textures.arr.size(); i++) {
        texToImage[i] = textures.arr[i].get("source").asInt(-1);
    }

    const JsonValue& materials = json.get("materials");
    out.materials.resize(std::max((size_t)1, materials.arr.size()));
    for (size_t i = 0; i < materials.arr.size(); i++) {
        const JsonValue& mat = materials.arr[i];
        GltfMaterial& m = out.materials[i];
        m.doubleSided = mat.get("doubleSided").asBool(false);
        const JsonValue* pbr = mat.find("pbrMetallicRoughness");
        if (pbr) {
            const JsonValue& bc = pbr->get("baseColorFactor");
            if (bc.isArray() && bc.arr.size() == 4) {
                m.baseColor = Vec4{bc.arr[0].asFloat(1), bc.arr[1].asFloat(1),
                                   bc.arr[2].asFloat(1), bc.arr[3].asFloat(1)};
            }
            const JsonValue& bct = pbr->get("baseColorTexture");
            if (bct.isObject()) {
                int t = bct.get("index").asInt(-1);
                if (t >= 0 && t < (int)texToImage.size()) m.texture = texToImage[t];
            }
        }
    }

    // ---------- nodes ----------
    const JsonValue& nodes = json.get("nodes");
    out.nodes.resize(nodes.arr.size());
    for (size_t i = 0; i < nodes.arr.size(); i++) {
        const JsonValue& n = nodes.arr[i];
        GltfNode& node = out.nodes[i];
        node.name = n.get("name").asString();
        node.mesh = n.get("mesh").asInt(-1);
        node.skin = n.get("skin").asInt(-1);
        for (const auto& c : n.get("children").arr) {
            int ci = c.asInt(-1);
            if (ci >= 0 && ci < (int)out.nodes.size()) {
                node.children.push_back(ci);
                out.nodes[ci].parent = (int)i;
            }
        }
        const JsonValue& matrix = n.get("matrix");
        if (matrix.isArray() && matrix.arr.size() == 16) {
            float m[16];
            for (int k = 0; k < 16; k++) m[k] = matrix.arr[k].asFloat();
            decomposeMatrix(m, node.translation, node.rotation, node.scale);
        } else {
            const JsonValue& t = n.get("translation");
            if (t.isArray() && t.arr.size() == 3)
                node.translation = {t.arr[0].asFloat(), t.arr[1].asFloat(), t.arr[2].asFloat()};
            const JsonValue& r = n.get("rotation");
            if (r.isArray() && r.arr.size() == 4) {
                node.rotation = Quat{r.arr[0].asFloat(), r.arr[1].asFloat(),
                                      r.arr[2].asFloat(), r.arr[3].asFloat()}.normalized();
            }
            const JsonValue& sc = n.get("scale");
            if (sc.isArray() && sc.arr.size() == 3)
                node.scale = {sc.arr[0].asFloat(), sc.arr[1].asFloat(), sc.arr[2].asFloat()};
        }
    }

    // scene roots
    const JsonValue& scenes = json.get("scenes");
    int sceneIdx = json.get("scene").asInt(0);
    if (sceneIdx >= 0 && sceneIdx < (int)scenes.arr.size()) {
        for (const auto& r : scenes.arr[sceneIdx].get("nodes").arr) {
            int ri = r.asInt(-1);
            if (ri >= 0 && ri < (int)out.nodes.size()) out.sceneRoots.push_back(ri);
        }
    }
    if (out.sceneRoots.empty()) {
        for (size_t i = 0; i < out.nodes.size(); i++) {
            if (out.nodes[i].parent < 0) out.sceneRoots.push_back((int)i);
        }
    }

    // ---------- meshes & primitives ----------
    const JsonValue& meshes = json.get("meshes");
    out.meshes.resize(meshes.arr.size());
    for (size_t mi = 0; mi < meshes.arr.size(); mi++) {
        const JsonValue& prims = meshes.arr[mi].get("primitives");
        for (const auto& prim : prims.arr) {
            if (prim.get("mode").asInt(4) != 4) continue;  // triangles only
            GltfPrimitive p;
            const JsonValue& attrs = prim.get("attributes");

            // Draco-compressed primitive?
            const JsonValue* draco = prim.find("extensions");
            const JsonValue* dracoExt = draco ? draco->find("KHR_draco_mesh_compression") : nullptr;
            if (dracoExt) {
                std::vector<std::string> order = {"POSITION", "NORMAL", "TEXCOORD_0", "JOINTS_0", "WEIGHTS_0"};
                int bv = dracoExt->get("bufferView").asInt(-1);
                if (bv < 0) continue;
                size_t off = (size_t)json.get("bufferViews").arr[bv].get("byteOffset").asNumber(0);
                size_t len = (size_t)json.get("bufferViews").arr[bv].get("byteLength").asNumber(0);
                if (off + len > binSize) continue;
                if (!decodeDraco(bin + off, len, *dracoExt, order, p)) {
                    out.error = "draco decode failed";
                    continue;
                }
            } else {
                auto read = [&](const char* name, int comps, std::vector<float>& dst) {
                    const JsonValue* a = attrs.find(name);
                    if (!a) return;
                    AccessorView v = makeView(json, a->asInt(-1), bin, binSize);
                    if (v.valid()) {
                        if (v.comps == comps) v.readFloats(dst);
                        else {
                            std::vector<float> tmp;
                            v.readFloats(tmp);
                            dst.resize((size_t)v.count * comps, 0.0f);
                            for (int i2 = 0; i2 < v.count; i2++)
                                for (int c = 0; c < comps && c < v.comps; c++)
                                    dst[(size_t)i2 * comps + c] = tmp[(size_t)i2 * v.comps + c];
                        }
                    }
                };
                read("POSITION", 3, p.positions);
                read("NORMAL", 3, p.normals);
                read("TEXCOORD_0", 2, p.uvs);
                read("JOINTS_0", 4, p.joints);
                read("WEIGHTS_0", 4, p.weights);
                p.vertexCount = (int)(p.positions.size() / 3);

                const JsonValue* idx = prim.find("indices");
                if (idx) {
                    AccessorView v = makeView(json, idx->asInt(-1), bin, binSize);
                    if (v.valid()) v.readIndices(p.indices);
                }
                if (p.indices.empty()) {
                    p.indices.resize((size_t)p.vertexCount);
                    for (uint32_t i2 = 0; i2 < (uint32_t)p.vertexCount; i2++) p.indices[i2] = i2;
                }
            }
            if (p.vertexCount == 0) continue;
            p.material = prim.get("material").asInt(-1);
            out.meshes[mi].primitives.push_back((int)out.primitives.size());
            out.primitives.push_back(std::move(p));
        }
    }

    // ---------- skins ----------
    const JsonValue& skins = json.get("skins");
    out.skins.resize(skins.arr.size());
    for (size_t si = 0; si < skins.arr.size(); si++) {
        const JsonValue& sk = skins.arr[si];
        GltfSkin& skin = out.skins[si];
        for (const auto& j : sk.get("joints").arr) {
            int ji = j.asInt(-1);
            if (ji >= 0 && ji < (int)out.nodes.size()) skin.joints.push_back(ji);
        }
        skin.inverseBind.resize(skin.joints.size(), Mat4::identity());
        AccessorView v = makeView(json, sk.get("inverseBindMatrices").asInt(-1), bin, binSize);
        if (v.valid() && v.comps == 16) {
            std::vector<float> tmp;
            v.readFloats(tmp);
            for (size_t k = 0; k < skin.joints.size() && k * 16 + 15 < tmp.size(); k++) {
                for (int c = 0; c < 16; c++) skin.inverseBind[k].m[c] = tmp[k * 16 + c];
            }
        }
    }

    // ---------- animations ----------
    const JsonValue& anims = json.get("animations");
    out.animations.resize(anims.arr.size());
    for (size_t ai = 0; ai < anims.arr.size(); ai++) {
        const JsonValue& an = anims.arr[ai];
        GltfAnimation& anim = out.animations[ai];
        anim.name = an.get("name").asString();
        if (anim.name.empty()) anim.name = "clip-" + std::to_string(ai);
        const JsonValue& sams = an.get("samplers");
        anim.samplers.resize(sams.arr.size());
        for (size_t si = 0; si < sams.arr.size(); si++) {
            const JsonValue& s = sams.arr[si];
            GltfAnimSampler& samp = anim.samplers[si];
            std::string interp = s.get("interpolation").asString();
            samp.step = (interp == "STEP");
            AccessorView tin = makeView(json, s.get("input").asInt(-1), bin, binSize);
            AccessorView tout = makeView(json, s.get("output").asInt(-1), bin, binSize);
            if (tin.valid()) tin.readFloats(samp.times);
            if (tout.valid()) {
                samp.stride = tout.comps;
                std::vector<float> raw;
                tout.readFloats(raw);
                // CUBICSPLINE: 3 values per key (in-tangent, value, out-tangent) — keep middle
                if (interp == "CUBICSPLINE") {
                    int st = tout.comps;
                    for (size_t k = 0; (k + 1) * 3 * st <= raw.size(); k++) {
                        for (int c = 0; c < st; c++) {
                            samp.values.push_back(raw[k * 3 * st + st + c]);
                        }
                    }
                } else {
                    samp.values = std::move(raw);
                }
            }
            if (!samp.times.empty() && samp.times.back() > anim.duration) {
                anim.duration = samp.times.back();
            }
        }
        const JsonValue& chans = an.get("channels");
        for (const auto& ch : chans.arr) {
            GltfAnimChannel c;
            c.sampler = ch.get("sampler").asInt(-1);
            const JsonValue& target = ch.get("target");
            c.node = target.get("node").asInt(-1);
            std::string path = target.get("path").asString();
            if (path == "translation") c.path = 0;
            else if (path == "rotation") c.path = 1;
            else if (path == "scale") c.path = 2;
            else continue;  // weights (morphs) unsupported
            if (c.node >= 0 && c.node < (int)out.nodes.size()) anim.channels.push_back(c);
        }
    }

    // ---------- bind-pose world matrices & bounds ----------
    std::vector<Mat4> world(out.nodes.size());
    std::function<void(int)> calcWorld = [&](int ni) {
        const GltfNode& n = out.nodes[ni];
        Mat4 local = n.local();
        world[ni] = n.parent >= 0 ? world[n.parent] * local : local;
        if (n.mesh >= 0 && n.mesh < (int)out.meshes.size()) {
            for (int pi : out.meshes[n.mesh].primitives) {
                const GltfPrimitive& p = out.primitives[pi];
                for (int vi = 0; vi < p.vertexCount; vi += 7) {  // sample for speed
                    Vec3 pos{p.positions[vi * 3], p.positions[vi * 3 + 1], p.positions[vi * 3 + 2]};
                    out.bounds.expand(world[ni].transformPoint(pos));
                }
            }
        }
        for (int c : n.children) calcWorld(c);
    };
    for (int r : out.sceneRoots) calcWorld(r);

    out.loaded = true;
    return true;
}

bool loadGlbFile(const std::string& path, GltfModel& out) {
    std::ifstream f(path, std::ios::binary | std::ios::ate);
    if (!f) {
        out.error = "cannot open file";
        return false;
    }
    std::streamsize sz = f.tellg();
    f.seekg(0, std::ios::beg);
    std::vector<uint8_t> buf((size_t)sz);
    if (!f.read((char*)buf.data(), sz)) {
        out.error = "read error";
        return false;
    }
    return loadGlb(buf.data(), buf.size(), out);
}

} // namespace rakan
