// host_tests.cpp — core engine tests against real GLB assets (no GL required)
#include <cmath>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <string>
#include <vector>

#include "../core/engine.h"

using namespace rakan;

static int failures = 0;
static void ok(bool cond, const char* msg) {
    if (cond) printf("  ✅ %s\n", msg);
    else { printf("  ❌ %s\n", msg); failures++; }
}

static std::vector<uint8_t> readFile(const std::string& p) {
    std::ifstream f(p, std::ios::binary | std::ios::ate);
    if (!f) return {};
    std::streamsize sz = f.tellg();
    f.seekg(0, std::ios::beg);
    std::vector<uint8_t> buf((size_t)sz);
    f.read((char*)buf.data(), sz);
    return buf;
}

static int jointCount(const GltfModel& m) {
    std::vector<bool> seen(m.nodes.size(), false);
    for (const auto& sk : m.skins)
        for (int j : sk.joints) seen[j] = true;
    int n = 0;
    for (bool b : seen) if (b) n++;
    return n;
}

int main(int argc, char** argv) {
    std::string modelsDir = argc > 1 ? argv[1] : "assets/models";

    struct Case {
        const char* file;
        const char* label;
        int minJoints;
        int minClips;
    };
    std::vector<Case> cases = {
        {"/characters/Xbot.glb", "Xbot (Mixamo)", 60, 7},
        {"/characters/Soldier.glb", "Soldier (Mixamo)", 45, 4},
        {"/characters/Michelle.glb", "Michelle (Mixamo)", 60, 2},
        {"/characters/RobotExpressive.glb", "RobotExpressive", 40, 14},
        {"/characters/Fox.glb", "Fox (Quaternius)", 20, 3},
        {"/characters/CesiumMan.glb", "CesiumMan", 18, 1},
        {"/characters/BrainStem.glb", "BrainStem", 15, 1},
        {"/characters/RiggedFigure.glb", "RiggedFigure", 18, 1},
        {"/characters/RiggedSimple.glb", "RiggedSimple", 2, 1},
        {"/places/VirtualCity.glb", "VirtualCity (city)", 0, 1},
        {"/places/LittlestTokyo.glb", "LittlestTokyo (city, DRACO)", 30, 1},
        {"/vehicles/ferrari.glb", "Ferrari (DRACO)", 0, 0},
    };

    printf("== GLB loading ==\n");
    GltfModel xbot;
    for (const auto& c : cases) {
        std::vector<uint8_t> bytes = readFile(modelsDir + c.file);
        GltfModel m;
        bool okLoad = !bytes.empty() && loadGlb(bytes.data(), bytes.size(), m);
        char buf[256];
        int joints = okLoad ? jointCount(m) : -1;
        int clips = okLoad ? (int)m.animations.size() : -1;
        snprintf(buf, sizeof(buf), "%s: joints=%d clips=%d nodes=%d prims=%d",
                 c.label, joints, clips, (int)m.nodes.size(), (int)m.primitives.size());
        ok(okLoad && joints >= c.minJoints && clips >= c.minClips, buf);
        if (!okLoad) printf("      error: %s\n", m.error.c_str());
        if (strcmp(c.label, "Xbot (Mixamo)") == 0 && okLoad) xbot = std::move(m);
    }

    printf("== Engine: animation + crossfade ==\n");
    {
        Engine engine;
        std::vector<uint8_t> bytes = readFile(modelsDir + "/characters/Xbot.glb");
        std::string err;
        int id = engine.createActor("xbot-test", bytes.data(), bytes.size(), "Xbot", err);
        ok(id > 0, "actor created");
        ActorInstance* a = engine.actor(id);
        ok(a != nullptr, "actor handle");
        if (a) {
            // record a bone position in rest
            int someNode = -1;
            for (size_t i = 0; i < a->nodes.size(); i++) {
                if (a->model->nodes[i].name.find("Hand") != std::string::npos) { someNode = (int)i; break; }
            }
            if (someNode < 0 && !a->nodes.empty()) someNode = (int)a->nodes.size() - 1;
            engine.update(0.016f);
            Vec3 before = a->world[someNode].transformPoint({0, 0, 0});
            engine.playClip(id, "walk", 0.2f, 1.0f, true);
            for (int i = 0; i < 90; i++) engine.update(0.016f);
            Vec3 after = a->world[someNode].transformPoint({0, 0, 0});
            ok(before.distance(after) > 0.02f, "walk clip moves bones");
            // crossfade to run
            engine.playClip(id, "run", 0.25f, 1.0f, true);
            for (int i = 0; i < 60; i++) engine.update(0.016f);
            bool finite = a->world[someNode].transformPoint({0, 0, 0}).finite();
            ok(finite && a->animator.currentClip() == "run", "crossfade to run");

            printf("== Engine: IK ==\n");
            // find an IK chain and pull its target
            ok(!a->ikChains.empty(), "IK chains auto-detected");
            if (!a->ikChains.empty()) {
                IkChain& ch = a->ikChains[0];
                int end = ch.endNode;
                Vec3 start = a->world[end].transformPoint({0, 0, 0});
                Vec3 target = start + Vec3{0.4f, 0.3f, 0.35f};
                engine.enableIk(id, ch.id, target);
                for (int i = 0; i < 30; i++) engine.update(0.016f);
                Vec3 finish = a->world[end].transformPoint({0, 0, 0});
                char buf[128];
                snprintf(buf, sizeof(buf), "IK %s pulled (%.2f -> %.2f)",
                         ch.id.c_str(), start.distance(target), finish.distance(target));
                ok(finish.distance(target) < start.distance(target) * 0.55f, buf);
                ok(finish.finite(), "IK no NaN");
                engine.disableIk(id, ch.id);
            }

            printf("== Engine: spring physics ==\n");
            // spine chain → spring
            int spine = -1;
            for (size_t i = 0; i < a->nodes.size(); i++) {
                std::string n = a->nodes[i].name;
                for (auto& c2 : n) c2 = (char)tolower((unsigned char)c2);
                if (n.find("spine") != std::string::npos) { spine = (int)i; break; }
            }
            ok(spine >= 0, "spine bone found");
            ok(engine.addSpringChain(id, spine, 4), "spring chain added");
            for (int i = 0; i < 150; i++) engine.update(0.016f);
            bool allFinite = true;
            for (const auto& c2 : engine.physics.chains()) {
                for (const auto& p : c2.chain.pos) if (!p.finite()) allFinite = false;
            }
            ok(allFinite, "spring particles stable");

            printf("== Engine: ragdoll ==\n");
            bool on = engine.toggleRagdoll(id);
            ok(on, "ragdoll enabled");
            for (int i = 0; i < 240; i++) engine.update(0.016f);
            bool hipsOk = false;
            for (const auto& c2 : engine.physics.chains()) { (void)c2; }
            // check node positions stayed above ground
            double minY = 1e9;
            for (size_t i = 0; i < a->nodes.size(); i++) {
                Vec3 p = a->world[i].transformPoint({0, 0, 0});
                if (p.finite()) minY = fmin(minY, (double)p.y);
                else allFinite = false;
            }
            hipsOk = minY > -1.0;
            char buf[128];
            snprintf(buf, sizeof(buf), "ragdoll rests (minY=%.2f)", minY);
            ok(hipsOk && allFinite, buf);
            bool off = engine.toggleRagdoll(id);
            ok(!off, "ragdoll restored");
            engine.update(0.016f);
            ok(true, "engine survives restore");
        }
    }

    printf("== Engine: city scene ==\n");
    {
        Engine engine;
        std::vector<uint8_t> bytes = readFile(modelsDir + "/places/LittlestTokyo.glb");
        std::string err;
        int id = engine.createActor("tokyo", bytes.data(), bytes.size(), "Tokyo", err);
        ok(id > 0, "LittlestTokyo (DRACO) loads");
        if (id > 0) {
            engine.playClip(id, engine.actor(id)->animator.clipNames()[0], 0, 1, true);
            for (int i = 0; i < 30; i++) engine.update(0.016f);
            Bounds b = engine.actor(id)->bounds;
            ok(b.valid() && b.size().x > 5.0f, "city has real-world scale");
        }
        // character on top of city
        std::vector<uint8_t> xb = readFile(modelsDir + "/characters/Soldier.glb");
        int id2 = engine.createActor("soldier", xb.data(), xb.size(), "Soldier", err);
        ok(id2 > 0, "second actor in same scene");
        engine.playClip(id2, "Idle", 0.3f, 1, true);
        for (int i = 0; i < 60; i++) engine.update(0.016f);
        ok(engine.actors().size() == 2, "two actors update together");
    }

    printf("== Engine: box primitives (buildings & sets) ==\n");
    {
        Engine engine;
        std::string err;
        int box = engine.createBoxActor("building", err);
        ok(box > 0, "box actor created");
        ActorInstance* a = engine.actor(box);
        ok(a != nullptr, "box actor resolves");
        if (a) {
            a->rootPos = {0, 2, 0};
            a->rootYaw = 0.5f;
            a->nodes[0].scale = {3, 4, 2};
            a->refreshWorld();
            a->computeBounds();
            Bounds b = a->bounds;
            ok(b.valid(), "box bounds valid");
            ok(b.size().y > 7.5f && b.size().y < 8.5f, "non-uniform node scale reaches bounds");
            ok(std::fabs(b.center().y - 2.0f) < 0.2f, "box centered at root position");
            a->tint = {0.4f, 0.5f, 0.6f};
            a->emissive = 1.0f;
            ok(a->emissive == 1.0f && a->tint.x == 0.4f, "box color & emissive stored");
            int box2 = engine.createBoxActor("tower", err);
            ok(box2 > 0 && box2 != box, "second box gets own actor");
            ok(engine.actor(box2)->model.get() == a->model.get(), "boxes share cached cube model");
            ok(engine.removeActor(box) && engine.removeActor(box2), "boxes removable");
        }
    }

    printf(failures == 0 ? "\nALL C++ CORE TESTS PASSED ✅\n" : "\n%d FAILURES ❌\n", failures);
    return failures == 0 ? 0 : 1;
}
