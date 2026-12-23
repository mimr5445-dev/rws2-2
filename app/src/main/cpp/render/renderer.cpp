// renderer.cpp — OpenGL ES 3.0 renderer: skinned/lit meshes, grid, skeleton, joints
#include "renderer.h"

#include <cstdio>
#include <cstring>

namespace rakan {
namespace {

const int MAX_BONES = 128;

const char* LIT_VS = R"(#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNormal;
layout(location=2) in vec2 aUV;
layout(location=3) in vec4 aJoints;
layout(location=4) in vec4 aWeights;
layout(std140) uniform BonesBlock { mat4 bones[128]; };
uniform mat4 uProj, uView, uModel;
uniform int uSkinned;
out vec3 vNormal;
out vec2 vUV;
out vec3 vWorldPos;
out float vDepth;
void main() {
    vec4 pos = vec4(aPos, 1.0);
    vec3 nrm = aNormal;
    if (uSkinned == 1) {
        ivec4 j = ivec4(aJoints + 0.5);
        mat4 skin = bones[j.x] * aWeights.x + bones[j.y] * aWeights.y
                  + bones[j.z] * aWeights.z + bones[j.w] * aWeights.w;
        pos = skin * pos;
        nrm = mat3(skin) * nrm;
    }
    vec4 world = uModel * pos;
    vWorldPos = world.xyz;
    vNormal = normalize(mat3(uModel) * nrm);
    vUV = aUV;
    vec4 viewPos = uView * world;
    vDepth = -viewPos.z;
    gl_Position = uProj * viewPos;
}
)";

const char* LIT_FS = R"(#version 300 es
precision mediump float;
in vec3 vNormal;
in vec2 vUV;
in vec3 vWorldPos;
in float vDepth;
uniform vec4 uBaseColor;
uniform float uMetallic, uRoughness;
uniform sampler2D uTex;
uniform int uUseTex;
uniform vec3 uHemiSky, uHemiGround;
uniform float uHemiInt;
uniform vec3 uKeyColor, uKeyDir;
uniform float uKeyInt;
uniform vec3 uFillColor, uFillDir;
uniform float uFillInt;
uniform vec3 uRimColor;
uniform float uRimInt;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform vec3 uCamPos;
uniform float uExposure;
uniform float uEmissive;
out vec4 frag;
void main() {
    vec4 base = uBaseColor;
    if (uUseTex == 1) base *= texture(uTex, vUV);
    vec3 N = normalize(vNormal);
    if (!gl_FrontFacing) N = -N;
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 albedo = base.rgb;
    vec3 amb = mix(uHemiGround, uHemiSky, N.y * 0.5 + 0.5) * uHemiInt;
    vec3 kd = normalize(uKeyDir);
    vec3 fd = normalize(uFillDir);
    vec3 diff = uKeyColor * max(dot(N, kd), 0.0) * uKeyInt
              + uFillColor * max(dot(N, fd), 0.0) * uFillInt;
    vec3 H = normalize(kd + V);
    float spec = pow(max(dot(N, H), 0.0), mix(64.0, 8.0, uRoughness)) * (1.0 - uRoughness * 0.65);
    vec3 rim = uRimColor * pow(1.0 - max(dot(N, V), 0.0), 2.5) * uRimInt;
    vec3 color = albedo * (amb + diff) + uKeyColor * spec * (0.35 + 0.65 * uMetallic) + rim;
    color *= uExposure;
    // مادة مضيئة: لون ذاتي لا تتأثر بالإضاءة
    color = mix(color, albedo, clamp(uEmissive, 0.0, 1.0));
    float fog = 1.0 - exp(-uFogDensity * uFogDensity * vDepth * vDepth);
    color = mix(color, uFogColor, clamp(fog, 0.0, 1.0));
    frag = vec4(color, base.a);
}
)";

const char* LINE_VS = R"(#version 300 es
layout(location=0) in vec3 aPos;
uniform mat4 uProj, uView, uModel;
uniform float uPointSize;
out float vDepth;
void main() {
    vec4 viewPos = uView * uModel * vec4(aPos, 1.0);
    vDepth = -viewPos.z;
    gl_Position = uProj * viewPos;
    gl_PointSize = uPointSize;
}
)";

const char* LINE_FS = R"(#version 300 es
precision mediump float;
in float vDepth;
uniform vec4 uColor;
uniform vec3 uFogColor;
uniform float uFogDensity;
out vec4 frag;
void main() {
    float fog = 1.0 - exp(-uFogDensity * uFogDensity * vDepth * vDepth);
    vec3 color = mix(uColor.rgb, uFogColor, clamp(fog, 0.0, 1.0));
    frag = vec4(color, uColor.a);
}
)";

void computeNormals(const std::vector<float>& pos, const std::vector<uint32_t>& idx,
                    std::vector<float>& out) {
    size_t n = pos.size() / 3;
    out.assign(n * 3, 0.0f);
    for (size_t i = 0; i + 2 < idx.size(); i += 3) {
        uint32_t a = idx[i], b = idx[i + 1], c = idx[i + 2];
        if (a >= n || b >= n || c >= n) continue;
        Vec3 p0{pos[a * 3], pos[a * 3 + 1], pos[a * 3 + 2]};
        Vec3 p1{pos[b * 3], pos[b * 3 + 1], pos[b * 3 + 2]};
        Vec3 p2{pos[c * 3], pos[c * 3 + 1], pos[c * 3 + 2]};
        Vec3 fn = (p1 - p0).cross(p2 - p0);
        for (uint32_t v : {a, b, c}) {
            out[v * 3] += fn.x;
            out[v * 3 + 1] += fn.y;
            out[v * 3 + 2] += fn.z;
        }
    }
    for (size_t i = 0; i < n; i++) {
        Vec3 v{out[i * 3], out[i * 3 + 1], out[i * 3 + 2]};
        v = v.normalized();
        out[i * 3] = v.x;
        out[i * 3 + 1] = v.y;
        out[i * 3 + 2] = v.z;
    }
}

} // namespace

GLuint Renderer::buildProgram(const char* vs, const char* fs, const char* label) {
    auto compile = [&](GLenum type, const char* src) -> GLuint {
        GLuint s = glCreateShader(type);
        glShaderSource(s, 1, &src, nullptr);
        glCompileShader(s);
        GLint ok = 0;
        glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
        if (!ok) {
            char log[1024];
            glGetShaderInfoLog(s, sizeof(log), nullptr, log);
            fprintf(stderr, "[rakan3d] %s shader error: %s\n", label, log);
            glDeleteShader(s);
            return 0;
        }
        return s;
    };
    GLuint v = compile(GL_VERTEX_SHADER, vs);
    GLuint f = compile(GL_FRAGMENT_SHADER, fs);
    if (!v || !f) return 0;
    GLuint p = glCreateProgram();
    glAttachShader(p, v);
    glAttachShader(p, f);
    glLinkProgram(p);
    glDeleteShader(v);
    glDeleteShader(f);
    GLint ok = 0;
    glGetProgramiv(p, GL_LINK_STATUS, &ok);
    if (!ok) {
        char log[1024];
        glGetProgramInfoLog(p, sizeof(log), nullptr, log);
        fprintf(stderr, "[rakan3d] %s link error: %s\n", label, log);
        glDeleteProgram(p);
        return 0;
    }
    return p;
}

GLuint Renderer::uploadTexture(const GltfTexture& tex) {
    if (!tex.valid()) return 0;
    GLuint id = 0;
    glGenTextures(1, &id);
    glBindTexture(GL_TEXTURE_2D, id);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, tex.width, tex.height, 0,
                 GL_RGBA, GL_UNSIGNED_BYTE, tex.rgba.data());
    glGenerateMipmap(GL_TEXTURE_2D);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
    glBindTexture(GL_TEXTURE_2D, 0);
    return id;
}

bool Renderer::init() {
    progLit = buildProgram(LIT_VS, LIT_FS, "lit");
    progLine = buildProgram(LINE_VS, LINE_FS, "line");
    if (!progLit || !progLine) return false;

    lit.uProj = glGetUniformLocation(progLit, "uProj");
    lit.uView = glGetUniformLocation(progLit, "uView");
    lit.uModel = glGetUniformLocation(progLit, "uModel");
    lit.uBaseColor = glGetUniformLocation(progLit, "uBaseColor");
    lit.uEmissive = glGetUniformLocation(progLit, "uEmissive");
    lit.uMetallic = glGetUniformLocation(progLit, "uMetallic");
    lit.uRoughness = glGetUniformLocation(progLit, "uRoughness");
    lit.uUseTex = glGetUniformLocation(progLit, "uUseTex");
    lit.uTex = glGetUniformLocation(progLit, "uTex");
    lit.uHemiSky = glGetUniformLocation(progLit, "uHemiSky");
    lit.uHemiGround = glGetUniformLocation(progLit, "uHemiGround");
    lit.uHemiInt = glGetUniformLocation(progLit, "uHemiInt");
    lit.uKeyColor = glGetUniformLocation(progLit, "uKeyColor");
    lit.uKeyDir = glGetUniformLocation(progLit, "uKeyDir");
    lit.uKeyInt = glGetUniformLocation(progLit, "uKeyInt");
    lit.uFillColor = glGetUniformLocation(progLit, "uFillColor");
    lit.uFillDir = glGetUniformLocation(progLit, "uFillDir");
    lit.uFillInt = glGetUniformLocation(progLit, "uFillInt");
    lit.uRimColor = glGetUniformLocation(progLit, "uRimColor");
    lit.uRimInt = glGetUniformLocation(progLit, "uRimInt");
    lit.uFogColor = glGetUniformLocation(progLit, "uFogColor");
    lit.uFogDensity = glGetUniformLocation(progLit, "uFogDensity");
    lit.uCamPos = glGetUniformLocation(progLit, "uCamPos");
    lit.uExposure = glGetUniformLocation(progLit, "uExposure");
    lit.uSkinned = glGetUniformLocation(progLit, "uSkinned");

    // skinning UBO
    GLuint blockIndex = glGetUniformBlockIndex(progLit, "BonesBlock");
    glUniformBlockBinding(progLit, blockIndex, 0);
    glGenBuffers(1, &lit.bonesUBO);
    glBindBuffer(GL_UNIFORM_BUFFER, lit.bonesUBO);
    glBufferData(GL_UNIFORM_BUFFER, sizeof(Mat4) * MAX_BONES, nullptr, GL_DYNAMIC_DRAW);
    glBindBufferBase(GL_UNIFORM_BUFFER, 0, lit.bonesUBO);
    glBindBuffer(GL_UNIFORM_BUFFER, 0);

    line.uProj = glGetUniformLocation(progLine, "uProj");
    line.uView = glGetUniformLocation(progLine, "uView");
    line.uModel = glGetUniformLocation(progLine, "uModel");
    line.uColor = glGetUniformLocation(progLine, "uColor");
    line.uPointSize = glGetUniformLocation(progLine, "uPointSize");
    line.uFogColor = glGetUniformLocation(progLine, "uFogColor");
    line.uFogDensity = glGetUniformLocation(progLine, "uFogDensity");

    // ---- ground grid (XZ plane, 1m cells, radius 20) ----
    std::vector<float> grid;
    auto pushLine = [&](float x0, float z0, float x1, float z1) {
        grid.insert(grid.end(), {x0, 0, z0, x1, 0, z1});
    };
    for (int i = -20; i <= 20; i++) {
        pushLine((float)i, -20, (float)i, 20);
        pushLine(-20, (float)i, 20, (float)i);
    }
    gridVertexCount = (int)(grid.size() / 3);
    glGenVertexArrays(1, &gridVao);
    glGenBuffers(1, &gridVbo);
    glBindVertexArray(gridVao);
    glBindBuffer(GL_ARRAY_BUFFER, gridVbo);
    glBufferData(GL_ARRAY_BUFFER, grid.size() * sizeof(float), grid.data(), GL_STATIC_DRAW);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, 3 * sizeof(float), (void*)0);
    glBindVertexArray(0);

    // ---- dynamic skeleton line buffer ----
    glGenVertexArrays(1, &skelVao);
    glGenBuffers(1, &skelVbo);
    glBindVertexArray(skelVao);
    glBindBuffer(GL_ARRAY_BUFFER, skelVbo);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, 3 * sizeof(float), (void*)0);
    glBindVertexArray(0);

    glEnable(GL_DEPTH_TEST);
    glEnable(GL_CULL_FACE);
    glCullFace(GL_BACK);
    ready_ = true;
    return true;
}

void Renderer::resize(int w, int h) {
    width_ = w > 0 ? w : 1;
    height_ = h > 0 ? h : 1;
    glViewport(0, 0, width_, height_);
}

int Renderer::uploadModel(const GltfModel& model) {
    GLModel gm;
    std::vector<GLuint> texIds(model.textures.size(), 0);

    for (size_t ni = 0; ni < model.nodes.size(); ni++) {
        const GltfNode& node = model.nodes[ni];
        if (node.mesh < 0) continue;
        GLMesh gmsh;
        gmsh.nodeIndex = (int)ni;
        const GltfMeshDef& mesh = model.meshes[node.mesh];
        for (int pi : mesh.primitives) {
            const GltfPrimitive& prim = model.primitives[pi];
            if (prim.vertexCount <= 0) continue;
            GLPrimitive gp;

            // interleave: pos3 normal3 uv2 joints4 weights4  (16 floats)
            std::vector<float> interleaved((size_t)prim.vertexCount * 16, 0.0f);
            std::vector<float> normals;
            const float* nrm = nullptr;
            if (!prim.normals.empty()) {
                nrm = prim.normals.data();
            } else {
                computeNormals(prim.positions, prim.indices, normals);
                nrm = normals.data();
            }
            bool hasUv = !prim.uvs.empty();
            bool hasSkin = !prim.joints.empty() && !prim.weights.empty();
            for (int v = 0; v < prim.vertexCount; v++) {
                float* d = &interleaved[(size_t)v * 16];
                d[0] = prim.positions[v * 3];
                d[1] = prim.positions[v * 3 + 1];
                d[2] = prim.positions[v * 3 + 2];
                d[3] = nrm[v * 3];
                d[4] = nrm[v * 3 + 1];
                d[5] = nrm[v * 3 + 2];
                if (hasUv) {
                    d[6] = prim.uvs[v * 2];
                    d[7] = prim.uvs[v * 2 + 1];
                }
                if (hasSkin) {
                    d[8] = prim.joints[v * 4];
                    d[9] = prim.joints[v * 4 + 1];
                    d[10] = prim.joints[v * 4 + 2];
                    d[11] = prim.joints[v * 4 + 3];
                    d[12] = prim.weights[v * 4];
                    d[13] = prim.weights[v * 4 + 1];
                    d[14] = prim.weights[v * 4 + 2];
                    d[15] = prim.weights[v * 4 + 3];
                }
            }
            gp.skinned = hasSkin;

            // indices
            std::vector<uint32_t> idx;
            if (!prim.indices.empty()) {
                idx = prim.indices;
            } else {
                idx.resize((size_t)prim.vertexCount);
                for (uint32_t i = 0; i < (uint32_t)prim.vertexCount; i++) idx[i] = i;
            }
            gp.indexCount = (int)idx.size();
            gp.vertexCount = prim.vertexCount;

            glGenVertexArrays(1, &gp.vao);
            glBindVertexArray(gp.vao);
            glGenBuffers(1, &gp.vbo);
            glBindBuffer(GL_ARRAY_BUFFER, gp.vbo);
            glBufferData(GL_ARRAY_BUFFER, interleaved.size() * sizeof(float),
                         interleaved.data(), GL_STATIC_DRAW);
            glGenBuffers(1, &gp.ibo);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, gp.ibo);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, idx.size() * sizeof(uint32_t),
                         idx.data(), GL_STATIC_DRAW);
            const GLsizei stride = 16 * sizeof(float);
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, stride, (void*)0);
            glEnableVertexAttribArray(1);
            glVertexAttribPointer(1, 3, GL_FLOAT, GL_FALSE, stride, (void*)(3 * sizeof(float)));
            glEnableVertexAttribArray(2);
            glVertexAttribPointer(2, 2, GL_FLOAT, GL_FALSE, stride, (void*)(6 * sizeof(float)));
            if (hasSkin) {
                glEnableVertexAttribArray(3);
                glVertexAttribPointer(3, 4, GL_FLOAT, GL_FALSE, stride, (void*)(8 * sizeof(float)));
                glEnableVertexAttribArray(4);
                glVertexAttribPointer(4, 4, GL_FLOAT, GL_FALSE, stride, (void*)(12 * sizeof(float)));
            }
            glBindVertexArray(0);

            // material
            if (prim.material >= 0 && prim.material < (int)model.materials.size()) {
                const GltfMaterial& mat = model.materials[prim.material];
                gp.baseColor = mat.baseColor;
                if (mat.texture >= 0 && mat.texture < (int)model.textures.size()) {
                    if (!texIds[mat.texture]) texIds[mat.texture] = uploadTexture(model.textures[mat.texture]);
                    gp.texture = texIds[mat.texture];
                }
            }
            gmsh.prims.push_back(gp);
        }
        gm.meshes.push_back(gmsh);
    }

    // skin palette (first skin; our models use one skin per mesh)
    if (!model.skins.empty()) {
        gm.jointNodes = model.skins[0].joints;
        gm.invBind = model.skins[0].inverseBind;
        gm.maxJoints = (int)gm.jointNodes.size();
        if (gm.maxJoints > MAX_BONES) gm.maxJoints = MAX_BONES;
    }

    models_.push_back(std::move(gm));
    modelByPtr_[&model] = (int)models_.size() - 1;
    return (int)models_.size() - 1;
}

void Renderer::render(const Engine& engine) {
    if (!ready_) return;

    const Lighting& L = engine.lighting;
    glViewport(0, 0, width_, height_);
    glClearColor(L.background.x, L.background.y, L.background.z, 1.0f);
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);

    float aspect = (float)width_ / (float)height_;
    Mat4 view = engine.camera.view();
    Mat4 proj = engine.camera.proj(aspect);
    Vec3 camPos = engine.camera.eye();

    // ================= lit meshes =================
    glUseProgram(progLit);
    glUniformMatrix4fv(lit.uProj, 1, GL_FALSE, proj.data());
    glUniformMatrix4fv(lit.uView, 1, GL_FALSE, view.data());
    glUniform3f(lit.uHemiSky, L.hemiSky.x, L.hemiSky.y, L.hemiSky.z);
    glUniform3f(lit.uHemiGround, L.hemiGround.x, L.hemiGround.y, L.hemiGround.z);
    glUniform1f(lit.uHemiInt, L.hemiIntensity);
    glUniform3f(lit.uKeyColor, L.keyColor.x, L.keyColor.y, L.keyColor.z);
    glUniform3f(lit.uKeyDir, L.keyDir.x, L.keyDir.y, L.keyDir.z);
    glUniform1f(lit.uKeyInt, L.keyIntensity);
    glUniform3f(lit.uFillColor, L.fillColor.x, L.fillColor.y, L.fillColor.z);
    glUniform3f(lit.uFillDir, L.fillDir.x, L.fillDir.y, L.fillDir.z);
    glUniform1f(lit.uFillInt, L.fillIntensity);
    glUniform3f(lit.uRimColor, L.rimColor.x, L.rimColor.y, L.rimColor.z);
    glUniform1f(lit.uRimInt, L.rimIntensity);
    glUniform3f(lit.uFogColor, L.fogColor.x, L.fogColor.y, L.fogColor.z);
    glUniform1f(lit.uFogDensity, L.fogDensity);
    glUniform3f(lit.uCamPos, camPos.x, camPos.y, camPos.z);
    glUniform1f(lit.uExposure, L.exposure);
    glUniform1i(lit.uTex, 0);
    glActiveTexture(GL_TEXTURE0);

    for (const auto& ap : engine.actors()) {
        const ActorInstance& a = *ap;
        auto it = modelByPtr_.find(a.model.get());
        if (it == modelByPtr_.end()) continue;
        const GLModel& gm = models_[it->second];
        Mat4 root = a.rootMatrix();
        glUniform1f(lit.uEmissive, a.emissive);

        for (const GLMesh& gmsh : gm.meshes) {
            if (gmsh.nodeIndex < 0 || gmsh.nodeIndex >= (int)a.world.size()) continue;
            Mat4 modelMat = root * a.world[gmsh.nodeIndex];

            bool skinnedDraw = gm.maxJoints > 0 && !gmsh.prims.empty() && gmsh.prims[0].skinned;
            if (skinnedDraw) {
                Mat4 invMeshWorld = a.world[gmsh.nodeIndex].inverse();
                std::vector<Mat4> bones((size_t)gm.maxJoints);
                for (int j = 0; j < gm.maxJoints; j++) {
                    int jn = gm.jointNodes[j];
                    Mat4 jointWorld = (jn >= 0 && jn < (int)a.world.size())
                                          ? a.world[jn]
                                          : Mat4::identity();
                    bones[j] = invMeshWorld * jointWorld * gm.invBind[j];
                }
                glBindBuffer(GL_UNIFORM_BUFFER, lit.bonesUBO);
                glBufferSubData(GL_UNIFORM_BUFFER, 0,
                                sizeof(Mat4) * gm.maxJoints, bones.data());
            }

            glUniformMatrix4fv(lit.uModel, 1, GL_FALSE, modelMat.data());

            for (const GLPrimitive& gp : gmsh.prims) {
                glUniform1i(lit.uSkinned, (gp.skinned && skinnedDraw) ? 1 : 0);
                glUniform4f(lit.uBaseColor, gp.baseColor.x * a.tint.x,
                            gp.baseColor.y * a.tint.y,
                            gp.baseColor.z * a.tint.z,
                            gp.baseColor.w);
                glUniform1f(lit.uMetallic, gp.metallic);
                glUniform1f(lit.uRoughness, gp.roughness);
                if (gp.texture) {
                    glUniform1i(lit.uUseTex, 1);
                    glBindTexture(GL_TEXTURE_2D, gp.texture);
                } else {
                    glUniform1i(lit.uUseTex, 0);
                    glBindTexture(GL_TEXTURE_2D, 0);
                }
                if (gp.baseColor.w < 0.999f) {
                    glEnable(GL_BLEND);
                    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                    glDepthMask(GL_FALSE);
                } else {
                    glDisable(GL_BLEND);
                    glDepthMask(GL_TRUE);
                }
                if (engine.selectedActor == a.id) {
                    // slight cyan tint for the selected actor
                    glUniform4f(lit.uBaseColor,
                                gp.baseColor.x * 0.85f + 0.10f,
                                gp.baseColor.y * 0.95f + 0.05f,
                                gp.baseColor.z * 1.05f + 0.15f,
                                gp.baseColor.w);
                }
                glBindVertexArray(gp.vao);
                glDrawElements(gp.mode, gp.indexCount, gp.indexType, nullptr);
                glBindVertexArray(0);
            }
        }
    }
    glDisable(GL_BLEND);
    glDepthMask(GL_TRUE);

    // ================= lines & points =================
    glUseProgram(progLine);
    glUniformMatrix4fv(line.uProj, 1, GL_FALSE, proj.data());
    glUniformMatrix4fv(line.uView, 1, GL_FALSE, view.data());
    glUniform3f(line.uFogColor, L.fogColor.x, L.fogColor.y, L.fogColor.z);
    glUniform1f(line.uFogDensity, L.fogDensity);

    Mat4 identity;
    glUniformMatrix4fv(line.uModel, 1, GL_FALSE, identity.data());

    if (engine.gridVisible()) {
        glUniform1f(line.uPointSize, 1.0f);
        // grid lines (gray-blue)
        glUniform4f(line.uColor, 0.22f, 0.28f, 0.40f, 0.75f);
        glBindVertexArray(gridVao);
        glDrawArrays(GL_LINES, 0, gridVertexCount);
        glBindVertexArray(0);
    }

    // skeleton lines + joint points per actor
    for (const auto& ap : engine.actors()) {
        const ActorInstance& a = *ap;
        if (!a.skeletonVisible && !a.jointsVisible) continue;
        Mat4 root = a.rootMatrix();

        if (a.skeletonVisible) {
            std::vector<float> lines;
            for (size_t i = 0; i < a.parents.size(); i++) {
                int p = a.parents[i];
                if (p < 0) continue;
                Vec3 w0 = (root * a.world[p]).transformPoint({0, 0, 0});
                Vec3 w1 = (root * a.world[i]).transformPoint({0, 0, 0});
                lines.insert(lines.end(), {w0.x, w0.y, w0.z, w1.x, w1.y, w1.z});
            }
            if (!lines.empty()) {
                glBindVertexArray(skelVao);
                glBindBuffer(GL_ARRAY_BUFFER, skelVbo);
                glBufferData(GL_ARRAY_BUFFER, lines.size() * sizeof(float),
                             lines.data(), GL_DYNAMIC_DRAW);
                glUniform4f(line.uColor, 1.0f, 0.55f, 0.18f, 0.9f);
                glDrawArrays(GL_LINES, 0, (GLsizei)(lines.size() / 3));
                glBindVertexArray(0);
            }
        }
        if (a.jointsVisible) {
            std::vector<float> pts;
            for (size_t i = 0; i < a.nodes.size(); i++) {
                if (a.nodes[i].mesh >= 0) continue;
                Vec3 w = (root * a.world[i]).transformPoint({0, 0, 0});
                pts.insert(pts.end(), {w.x, w.y, w.z});
            }
            if (!pts.empty()) {
                glBindVertexArray(skelVao);
                glBindBuffer(GL_ARRAY_BUFFER, skelVbo);
                glBufferData(GL_ARRAY_BUFFER, pts.size() * sizeof(float),
                             pts.data(), GL_DYNAMIC_DRAW);
                glUniform4f(line.uColor, 1.0f, 0.85f, 0.25f, 1.0f);
                glUniform1f(line.uPointSize, 7.0f);
                glDrawArrays(GL_POINTS, 0, (GLsizei)(pts.size() / 3));
                glBindVertexArray(0);
            }
        }
    }
}

bool Renderer::captureFrame(uint8_t* rgbaOut) {
    if (!ready_ || !rgbaOut) return false;
    const int w = width_, h = height_;
    std::vector<uint8_t> tmp((size_t)w * h * 4);
    glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, tmp.data());
    // flip vertically (GL reads bottom-up)
    for (int y = 0; y < h; y++) {
        memcpy(rgbaOut + (size_t)y * w * 4,
               tmp.data() + (size_t)(h - 1 - y) * w * 4,
               (size_t)w * 4);
    }
    return true;
}

void Renderer::shutdown() {
    if (!ready_) return;
    for (auto& gm : models_) {
        for (auto& m : gm.meshes) {
            for (auto& p : m.prims) {
                if (p.vao) glDeleteVertexArrays(1, &p.vao);
                if (p.vbo) glDeleteBuffers(1, &p.vbo);
                if (p.ibo) glDeleteBuffers(1, &p.ibo);
            }
        }
    }
    models_.clear();
    modelByPtr_.clear();
    if (gridVao) glDeleteVertexArrays(1, &gridVao);
    if (gridVbo) glDeleteBuffers(1, &gridVbo);
    if (skelVao) glDeleteVertexArrays(1, &skelVao);
    if (skelVbo) glDeleteBuffers(1, &skelVbo);
    if (lit.bonesUBO) glDeleteBuffers(1, &lit.bonesUBO);
    if (progLit) glDeleteProgram(progLit);
    if (progLine) glDeleteProgram(progLine);
    progLit = progLine = 0;
    ready_ = false;
}

} // namespace rakan
