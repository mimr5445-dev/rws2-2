// jni_bridge.cpp — JNI command bus between Kotlin UI and the native engine
#include <jni.h>

#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>

#include <cctype>
#include <cstdio>
#include <cstring>
#include <map>
#include <memory>
#include <string>
#include <vector>

#include "core/engine.h"
#include "core/mini_json.h"
#include "render/renderer.h"

#define LOG_TAG "rakan3d"
#define ALOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

using namespace rakan;

namespace {

struct NativeScene {
    Engine engine;
    Renderer renderer;
    bool glReady = false;
    std::map<std::string, int> boxActors;   // مفتاح المكعب → معرف الممثل
    std::vector<const void*> uploaded;  // GltfModel* already uploaded
    float timeScaleGlobal = 1.0f;

    bool modelUploaded(const GltfModel* m) const {
        for (const void* p : uploaded)
            if (p == m) return true;
        return false;
    }
    void markUploaded(const GltfModel* m) { uploaded.push_back(m); }
};

NativeScene* scene(jlong handle) {
    return reinterpret_cast<NativeScene*>(handle);
}

std::string jstr2std(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

Vec3 jsonVec3(const JsonValue& v, Vec3 def = {0, 0, 0}) {
    if (v.isArray() && v.arr.size() >= 3) {
        return {v.arr[0].asFloat(), v.arr[1].asFloat(), v.arr[2].asFloat()};
    }
    return def;
}

std::string handleCommand(NativeScene* sc, const std::string& jsonText) {
    JsonValue cmd;
    if (!jsonParse(jsonText, cmd) || !cmd.isObject()) {
        return R"({"ok":false,"error":"bad json"})";
    }
    const std::string& c = cmd.get("cmd").asString();
    int actor = cmd.get("actor").asInt(-1);

    if (c == "ping") {
        return R"({"ok":true,"engine":"rakan-cpp"})";
    }
    if (c == "scene") {
        return sc->engine.sceneJson();
    }
    if (c == "actorInfo") {
        return sc->engine.actorInfoJson(actor);
    }
    if (c == "removeActor") {
        bool ok = sc->engine.removeActor(actor);
        return ok ? R"({"ok":true})" : R"({"ok":false,"error":"no actor"})";
    }
    if (c == "box") {
        // مكعب/مبنى/ديكور: يُنشأ أو يُحدَّث بالمفتاح key — حجم غير منتظم + لون + إضاءة ذاتية
        std::string key = cmd.get("key").asString();
        if (key.empty()) key = cmd.get("name").asString();
        if (key.empty()) return R"({"ok":false,"error":"key"})";
        int id = -1;
        auto it = sc->boxActors.find(key);
        if (it != sc->boxActors.end() && sc->engine.actor(it->second)) {
            id = it->second;
        } else {
            std::string err;
            id = sc->engine.createBoxActor(key, err);
            if (id < 0) return R"({"ok":false,"error":"create"})";
            sc->boxActors[key] = id;
        }
        ActorInstance* a = sc->engine.actor(id);
        if (!a) return R"({"ok":false,"error":"actor"})";
        if (cmd.find("pos")) a->rootPos = jsonVec3(cmd.get("pos"), a->rootPos);
        if (cmd.find("rotY")) a->rootYaw = cmd.get("rotY").asFloat(a->rootYaw);
        if (cmd.find("color")) a->tint = jsonVec3(cmd.get("color"), a->tint);
        a->emissive = cmd.get("emissive").asBool(false) ? 1.0f : 0.0f;
        if (cmd.find("size")) {
            Vec3 s = jsonVec3(cmd.get("size"), {1, 1, 1});
            if (!a->nodes.empty()) {
                a->nodes[0].scale = s;
                a->animator.captureRest(a->nodes);
            }
        }
        a->refreshWorld();
        a->computeBounds();
        char out[64];
        snprintf(out, sizeof(out), R"({"ok":true,"actor":%d})", id);
        return out;
    }
    if (c == "boxRemove") {
        std::string key = cmd.get("key").asString();
        auto it = sc->boxActors.find(key);
        if (it == sc->boxActors.end()) return R"({"ok":false,"error":"no key"})";
        sc->engine.removeActor(it->second);
        sc->boxActors.erase(it);
        return R"({"ok":true})";
    }
    if (c == "playClip") {
        float fade = cmd.get("fade").asFloat(0.3f);
        float speed = cmd.get("speed").asFloat(1.0f);
        bool loop = cmd.get("loop").asBool(true);
        bool ok = sc->engine.playClip(actor, cmd.get("clip").asString(), fade, speed, loop);
        return ok ? R"({"ok":true})" : R"({"ok":false,"error":"clip"})";
    }
    if (c == "actorClips") {
        ActorInstance* a = sc->engine.actor(actor);
        if (!a) return R"({"ok":false})";
        std::string out = R"({"ok":true,"clips":[)";
        auto names = a->animator.clipNames();
        for (size_t i = 0; i < names.size(); i++) {
            if (i) out += ",";
            out += "\"" + names[i] + "\"";
        }
        out += "],\"bones\":[";
        bool first = true;
        for (size_t i = 0; i < a->nodes.size(); i++) {
            if (a->nodes[i].name.empty()) continue;
            if (!first) out += ",";
            first = false;
            char b[64];
            snprintf(b, sizeof(b), "{\"node\":%zu,\"name\":\"", i);
            out += b;
            for (char ch : a->nodes[i].name) {
                if (ch == '"' || ch == '\\') out += '\\';
                out += ch;
            }
            out += "\"}";
        }
        out += "]}";
        return out;
    }
    if (c == "stopClip") {
        bool ok = sc->engine.stopClip(actor, cmd.get("fade").asFloat(0.3f));
        return ok ? R"({"ok":true})" : R"({"ok":false})";
    }
    if (c == "setTimeScale") {
        sc->engine.setTimeScale(actor, cmd.get("t").asFloat(1.0f));
        return R"({"ok":true})";
    }
    if (c == "seek") {
        ActorInstance* a = sc->engine.actor(actor);
        if (!a) return R"({"ok":false})";
        a->animator.seek(cmd.get("t").asFloat(0.0f));
        return R"({"ok":true})";
    }
    if (c == "clipTime") {
        ActorInstance* a = sc->engine.actor(actor);
        if (!a) return R"({"ok":false})";
        char buf[128];
        snprintf(buf, sizeof(buf), R"({"ok":true,"t":%.3f,"duration":%.3f})",
                 a->animator.time(), a->animator.clipDuration(a->animator.currentClip()));
        return buf;
    }
    if (c == "setTint") {
        ActorInstance* a = sc->engine.actor(actor);
        if (!a) return R"({"ok":false})";
        a->tint = jsonVec3(cmd.get("color"), {1, 1, 1});
        return R"({"ok":true})";
    }
    if (c == "enableIk" || c == "moveIkTarget") {
        Vec3 t = jsonVec3(cmd.get("target"));
        bool ok = (c == "enableIk")
                      ? sc->engine.enableIk(actor, cmd.get("chain").asString(), t)
                      : sc->engine.moveIkTarget(actor, cmd.get("chain").asString(), t);
        return ok ? R"({"ok":true})" : R"({"ok":false,"error":"chain"})";
    }
    if (c == "ikGrab") {
        // enable a chain with target slightly offset from its current end effector
        ActorInstance* a = sc->engine.actor(actor);
        if (!a) return R"({"ok":false})";
        const std::string& chainId = cmd.get("chain").asString();
        for (auto& ch : a->ikChains) {
            if (ch.id == chainId) {
                a->refreshWorld();
                Mat4 root = a->rootMatrix();
                Vec3 end = (root * a->world[ch.endNode]).transformPoint({0, 0, 0});
                Vec3 off = jsonVec3(cmd.get("offset"), {0.25f, 0.12f, 0.2f});
                Vec3 target = end + off;
                bool ok = sc->engine.enableIk(actor, chainId, target);
                return ok ? R"({"ok":true})" : R"({"ok":false})";
            }
        }
        return R"({"ok":false,"error":"chain"})";
    }
    if (c == "disableIk") {
        bool ok = sc->engine.disableIk(actor, cmd.get("chain").asString());
        return ok ? R"({"ok":true})" : R"({"ok":false})";
    }
    if (c == "addSpringChain") {
        int bone = cmd.get("bone").asInt(-1);
        if (bone < 0) {
            // auto-pick a chain root: hips/spine/tail/hair-like node
            ActorInstance* a = sc->engine.actor(actor);
            if (a && a->model) {
                const char* keys[] = {"hips", "spine", "tail", "hair", "skirt", "coat", "cloak", "belt"};
                int best = -1;
                size_t bestLen = (size_t)-1;
                for (size_t i = 0; i < a->model->nodes.size(); i++) {
                    std::string n = a->model->nodes[i].name;
                    for (auto& c2 : n) c2 = (char)tolower((unsigned char)c2);
                    for (const char* k : keys) {
                        if (n.find(k) != std::string::npos && n.size() < bestLen) {
                            best = (int)i;
                            bestLen = n.size();
                            break;
                        }
                    }
                }
                if (best < 0 && !a->model->nodes.empty()) best = 0;
                bone = best;
            }
        }
        bool ok = sc->engine.addSpringChain(actor, bone, cmd.get("depth").asInt(4));
        return ok ? R"({"ok":true})" : R"({"ok":false,"error":"bone"})";
    }
    if (c == "toggleRagdoll") {
        bool ok = sc->engine.toggleRagdoll(actor);
        return ok ? R"({"ok":true})" : R"({"ok":false})";
    }
    if (c == "setSpring") {
        PhysicsParams& p = sc->engine.physics.params;
        if (cmd.find("stiffness")) p.stiffness = cmd.get("stiffness").asFloat(p.stiffness);
        if (cmd.find("damping")) p.damping = cmd.get("damping").asFloat(p.damping);
        if (cmd.find("wind")) p.wind = cmd.get("wind").asFloat(p.wind);
        if (cmd.find("gravity")) p.gravity = cmd.get("gravity").asFloat(p.gravity);
        sc->engine.physics.setStiffnessAll(p.stiffness);
        sc->engine.physics.setDampingAll(p.damping);
        return R"({"ok":true})";
    }
    if (c == "transformActor") {
        ActorInstance* a = sc->engine.actor(actor);
        if (!a) return R"({"ok":false})";
        if (cmd.find("pos")) a->rootPos = jsonVec3(cmd.get("pos"), a->rootPos);
        if (cmd.find("yaw")) a->rootYaw = cmd.get("yaw").asFloat(a->rootYaw);
        if (cmd.find("scale")) a->rootScale = cmd.get("scale").asFloat(a->rootScale);
        return R"({"ok":true})";
    }
    if (c == "setSkeleton" || c == "setJoints") {
        ActorInstance* a = sc->engine.actor(actor);
        if (!a) return R"({"ok":false})";
        bool on = cmd.get("on").asBool(true);
        if (c == "setSkeleton") a->skeletonVisible = on;
        else a->jointsVisible = on;
        return R"({"ok":true})";
    }
    if (c == "setSkeletonAll" || c == "setJointsAll") {
        bool on = cmd.get("on").asBool(true);
        if (c == "setSkeletonAll") sc->engine.setSkeletonAll(on);
        else sc->engine.setJointsAll(on);
        return R"({"ok":true})";
    }
    if (c == "setGrid") {
        sc->engine.setGridVisible(cmd.get("on").asBool(true));
        return R"({"ok":true})";
    }
    if (c == "select") {
        sc->engine.selectedActor = actor;
        return R"({"ok":true})";
    }
    if (c == "lighting") {
        if (cmd.find("preset")) {
            sc->engine.lighting.applyPreset(cmd.get("preset").asInt(0));
        }
        if (cmd.find("grid")) sc->engine.setGridVisible(cmd.get("grid").asBool(true));
        return R"({"ok":true})";
    }
    if (c == "background") {
        Vec3 col = jsonVec3(cmd.get("color"));
        sc->engine.lighting.background = col;
        return R"({"ok":true})";
    }
    if (c == "camera") {
        const std::string& act = cmd.get("action").asString();
        if (act == "set") {
            // تعيين صريح لحالة الكاميرا (مدار/هدف/مسافة)
            if (cmd.find("yaw")) sc->engine.camera.yaw = cmd.get("yaw").asFloat();
            if (cmd.find("pitch")) sc->engine.camera.pitch = cmd.get("pitch").asFloat();
            if (cmd.find("distance")) sc->engine.camera.distance = cmd.get("distance").asFloat();
            if (cmd.find("target")) sc->engine.camera.target = jsonVec3(cmd.get("target"), sc->engine.camera.target);
        } else if (act == "orbit") {
            sc->engine.camera.orbit(cmd.get("dx").asFloat(), cmd.get("dy").asFloat());
        } else if (act == "pan") {
            sc->engine.camera.pan(cmd.get("dx").asFloat(), cmd.get("dy").asFloat());
        } else if (act == "zoom") {
            sc->engine.camera.zoom(cmd.get("dz").asFloat());
        } else if (act == "frame") {
            ActorInstance* a = sc->engine.actor(actor);
            if (a) {
                a->computeBounds();
                sc->engine.camera.frame(a->bounds);
            }
        } else if (act == "reset") {
            sc->engine.camera = Camera();
        }
        return R"({"ok":true})";
    }
    if (c == "pick") {
        // x,y in NDC [-1,1]
        float x = cmd.get("x").asFloat();
        float y = cmd.get("y").asFloat();
        Mat4 inv = (sc->engine.camera.proj(1.0f) * sc->engine.camera.view()).inverse();
        Vec3 nearP = inv.transformPoint({x, y, -1.0f});
        Vec3 farP = inv.transformPoint({x, y, 1.0f});
        Vec3 dir = (farP - nearP).normalized();
        int hit = sc->engine.pickActor(nearP, dir);
        if (hit >= 0) sc->engine.selectedActor = hit;
        char buf[64];
        snprintf(buf, sizeof(buf), R"({"ok":true,"actor":%d})", hit);
        return buf;
    }
    return R"({"ok":false,"error":"unknown cmd"})";
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_aistudio_rakanstudio_studio3d_RakanNativeEngine_nativeCreate(
    JNIEnv*, jclass) {
    auto* sc = new NativeScene();
    ALOGD("native scene created");
    return reinterpret_cast<jlong>(sc);
}

JNIEXPORT void JNICALL
Java_com_aistudio_rakanstudio_studio3d_RakanNativeEngine_nativeDestroy(
    JNIEnv*, jclass, jlong handle) {
    delete scene(handle);
}

JNIEXPORT jboolean JNICALL
Java_com_aistudio_rakanstudio_studio3d_RakanNativeEngine_nativeOnSurfaceCreated(
    JNIEnv*, jclass, jlong handle) {
    NativeScene* sc = scene(handle);
    if (!sc) return JNI_FALSE;
    sc->renderer.shutdown();
    bool ok = sc->renderer.init();
    sc->glReady = ok;
    // upload any models already loaded
    if (ok) {
        for (const auto& ap : sc->engine.actors()) {
            const GltfModel* m = ap->model.get();
            if (m && !sc->modelUploaded(m)) {
                sc->renderer.uploadModel(*m);
                sc->markUploaded(m);
            }
        }
    }
    ALOGD("surface created, gl=%d", ok ? 1 : 0);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_aistudio_rakanstudio_studio3d_RakanNativeEngine_nativeSurfaceChanged(
    JNIEnv*, jclass, jlong handle, jint w, jint h) {
    NativeScene* sc = scene(handle);
    if (sc && sc->glReady) sc->renderer.resize(w, h);
}

JNIEXPORT void JNICALL
Java_com_aistudio_rakanstudio_studio3d_RakanNativeEngine_nativeFrame(
    JNIEnv* env, jclass, jlong handle, jfloat dt, jbyteArray jcapture) {
    NativeScene* sc = scene(handle);
    if (!sc) return;
    sc->engine.update(dt * sc->timeScaleGlobal);
    if (!sc->glReady) return;
    // رفع أي نماذج حُمِّلت من خيط آخر ولم تُرفع بعد (متانة: التحميل من أي خيط آمن)
    for (const auto& ap : sc->engine.actors()) {
        if (ap->model && !sc->modelUploaded(ap->model.get())) {
            sc->renderer.uploadModel(*ap->model);
            sc->markUploaded(ap->model.get());
        }
    }
    sc->renderer.render(sc->engine);
    if (jcapture) {
        jsize cap = env->GetArrayLength(jcapture);
        size_t need = (size_t)sc->renderer.width() * sc->renderer.height() * 4;
        if ((size_t)cap == need && need > 0) {
            std::vector<uint8_t> rgba(need);
            if (sc->renderer.captureFrame(rgba.data())) {
                env->SetByteArrayRegion(jcapture, 0, (jsize)need,
                                        reinterpret_cast<const jbyte*>(rgba.data()));
            }
        }
    }
}

JNIEXPORT jstring JNICALL
Java_com_aistudio_rakanstudio_studio3d_RakanNativeEngine_nativeCall(
    JNIEnv* env, jclass, jlong handle, jstring json) {
    NativeScene* sc = scene(handle);
    if (!sc) return env->NewStringUTF(R"({"ok":false,"error":"no scene"})");
    std::string out = handleCommand(sc, jstr2std(env, json));
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jint JNICALL
Java_com_aistudio_rakanstudio_studio3d_RakanNativeEngine_nativeLoadAsset(
    JNIEnv* env, jclass, jlong handle, jstring jpath, jstring jname, jbyteArray jdata) {
    NativeScene* sc = scene(handle);
    if (!sc) return -1;
    std::string path = jstr2std(env, jpath);
    std::string name = jstr2std(env, jname);
    jsize len = env->GetArrayLength(jdata);
    std::vector<uint8_t> bytes((size_t)len);
    env->GetByteArrayRegion(jdata, 0, len, reinterpret_cast<jbyte*>(bytes.data()));

    std::string err;
    int id = sc->engine.createActor(path, bytes.data(), bytes.size(), name, err);
    if (id < 0) {
        ALOGE("loadAsset %s failed: %s", path.c_str(), err.c_str());
        return -1;
    }
    ActorInstance* a = sc->engine.actor(id);
    if (sc->glReady && a && a->model && !sc->modelUploaded(a->model.get())) {
        sc->renderer.uploadModel(*a->model);
        sc->markUploaded(a->model.get());
    }
    ALOGD("loadAsset %s -> actor %d", path.c_str(), id);
    return id;
}

JNIEXPORT void JNICALL
Java_com_aistudio_rakanstudio_studio3d_RakanNativeEngine_nativeTouch(
    JNIEnv*, jclass, jlong handle, jint action, jfloat x, jfloat y,
    jfloat dx, jfloat dy, jfloat dz) {
    NativeScene* sc = scene(handle);
    if (!sc) return;
    switch (action) {
        case 0: sc->engine.camera.orbit(dx, dy); break;
        case 1: sc->engine.camera.pan(dx, dy); break;
        case 2: sc->engine.camera.zoom(dz); break;
        case 3: {
            // tap → pick at NDC coords
            float ndcX = x * 2.0f - 1.0f;
            float ndcY = 1.0f - y * 2.0f;
            Mat4 inv = (sc->engine.camera.proj(1.0f) * sc->engine.camera.view()).inverse();
            Vec3 nearP = inv.transformPoint({ndcX, ndcY, -1.0f});
            Vec3 farP = inv.transformPoint({ndcX, ndcY, 1.0f});
            Vec3 dir = (farP - nearP).normalized();
            int hit = sc->engine.pickActor(nearP, dir);
            if (hit >= 0) sc->engine.selectedActor = hit;
            break;
        }
        default: break;
    }
}

} // extern "C"
