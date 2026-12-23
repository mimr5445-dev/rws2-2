// renderer.h — OpenGL ES 3.0 renderer for the Rakan native engine
#pragma once

#include <GLES3/gl3.h>

#include <string>
#include <unordered_map>
#include <vector>

#include "engine.h"

namespace rakan {

struct GLPrimitive {
    GLuint vao = 0, vbo = 0, ibo = 0;
    int indexCount = 0;
    int vertexCount = 0;
    GLenum indexType = GL_UNSIGNED_SHORT;
    GLenum mode = GL_TRIANGLES;
    bool skinned = false;
    Vec4 baseColor{0.8f, 0.8f, 0.85f, 1.0f};
    float metallic = 0.0f;
    float roughness = 1.0f;
    GLuint texture = 0;
};

struct GLMesh {
    int nodeIndex = -1;
    std::vector<GLPrimitive> prims;
};

struct GLModel {
    std::vector<GLMesh> meshes;
    // skin data: joint node indices + inverse bind matrices
    std::vector<int> jointNodes;
    std::vector<Mat4> invBind;
    int maxJoints = 0;
};

class Renderer {
public:
    bool init();
    void resize(int w, int h);
    // upload GL model data; returns model slot index
    int uploadModel(const GltfModel& model);
    void render(const Engine& engine);
    // read back the current framebuffer (RGBA8, top-down rows).
    // rgbaOut must hold width()*height()*4 bytes. Call on the GL thread after render().
    bool captureFrame(uint8_t* rgbaOut);
    int width() const { return width_; }
    int height() const { return height_; }
    void shutdown();
    ~Renderer() { shutdown(); }

private:
    GLuint buildProgram(const char* vs, const char* fs, const char* label);
    GLuint uploadTexture(const GltfTexture& tex);

    // programs
    GLuint progLit = 0;     // skinned/static lit mesh
    GLuint progLine = 0;    // colored lines & points (grid, skeleton, joints)

    // uniforms cached as locations
    struct LitLocs {
        GLint uProj, uView, uModel, uBaseColor, uMetallic, uRoughness, uUseTex, uTex;
        GLint uHemiSky, uHemiGround, uHemiInt, uKeyColor, uKeyDir, uKeyInt;
        GLint uFillColor, uFillDir, uFillInt, uRimColor, uRimInt;
        GLint uFogColor, uFogDensity, uCamPos, uExposure, uSkinned, uEmissive;
        GLuint bonesUBO = 0;
        GLuint bonesBinding = 0;
    } lit;

    struct LineLocs {
        GLint uProj, uView, uModel, uColor, uPointSize, uFogColor, uFogDensity;
    } line;

    // grid
    GLuint gridVao = 0, gridVbo = 0;
    int gridVertexCount = 0;

    // skeleton dynamic buffers (one big VBO reused per actor)
    GLuint skelVao = 0, skelVbo = 0;

    std::vector<GLModel> models_;
    std::unordered_map<const void*, int> modelByPtr_;  // GltfModel* → slot

    int width_ = 1, height_ = 1;
    bool ready_ = false;
};

} // namespace rakan
