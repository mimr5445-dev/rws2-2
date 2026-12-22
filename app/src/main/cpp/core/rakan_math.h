// rakan_math.h — minimal 3D math for the Rakan native engine (header-only)
#pragma once
#include <cmath>
#include <cstring>

namespace rakan {

constexpr float PI = 3.14159265358979323846f;
inline float clampf(float v, float a, float b) { return v < a ? a : (v > b ? b : v); }
inline float lerpf(float a, float b, float t) { return a + (b - a) * t; }
inline float deg2rad(float d) { return d * PI / 180.0f; }
inline float rad2deg(float r) { return r * 180.0f / PI; }

struct Vec2 {
    float x = 0, y = 0;
    Vec2() = default;
    Vec2(float x_, float y_) : x(x_), y(y_) {}
};

struct Vec3 {
    float x = 0, y = 0, z = 0;
    Vec3() = default;
    Vec3(float x_, float y_, float z_) : x(x_), y(y_), z(z_) {}
    Vec3 operator+(const Vec3& o) const { return {x + o.x, y + o.y, z + o.z}; }
    Vec3 operator-(const Vec3& o) const { return {x - o.x, y - o.y, z - o.z}; }
    Vec3 operator*(float s) const { return {x * s, y * s, z * s}; }
    Vec3 operator-() const { return {-x, -y, -z}; }
    Vec3& operator+=(const Vec3& o) { x += o.x; y += o.y; z += o.z; return *this; }
    Vec3& operator-=(const Vec3& o) { x -= o.x; y -= o.y; z -= o.z; return *this; }
    Vec3& operator*=(float s) { x *= s; y *= s; z *= s; return *this; }
    float dot(const Vec3& o) const { return x * o.x + y * o.y + z * o.z; }
    Vec3 cross(const Vec3& o) const {
        return {y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x};
    }
    float lengthSq() const { return x * x + y * y + z * z; }
    float length() const { return std::sqrt(lengthSq()); }
    Vec3 normalized() const {
        float l = length();
        return l > 1e-8f ? Vec3{x / l, y / l, z / l} : Vec3{0, 0, 0};
    }
    void normalize() { *this = normalized(); }
    float distance(const Vec3& o) const { return (*this - o).length(); }
    bool finite() const {
        return std::isfinite(x) && std::isfinite(y) && std::isfinite(z);
    }
    Vec3 lerp(const Vec3& o, float t) const {
        return {x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t};
    }
};

struct Vec4 {
    float x = 0, y = 0, z = 0, w = 0;
    Vec4() = default;
    Vec4(float x_, float y_, float z_, float w_) : x(x_), y(y_), z(z_), w(w_) {}
    Vec4(const Vec3& v, float w_) : x(v.x), y(v.y), z(v.z), w(w_) {}
    Vec3 xyz() const { return {x, y, z}; }
};

struct Quat {
    float x = 0, y = 0, z = 0, w = 1;
    Quat() = default;
    Quat(float x_, float y_, float z_, float w_) : x(x_), y(y_), z(z_), w(w_) {}
    Quat operator*(const Quat& o) const {
        return {
            w * o.x + x * o.w + y * o.z - z * o.y,
            w * o.y - x * o.z + y * o.w + z * o.x,
            w * o.z + x * o.y - y * o.x + z * o.w,
            w * o.w - x * o.x - y * o.y - z * o.z,
        };
    }
    Quat conjugate() const { return {-x, -y, -z, w}; }
    float lengthSq() const { return x * x + y * y + z * z + w * w; }
    Quat normalized() const {
        float l = std::sqrt(lengthSq());
        return l > 1e-8f ? Quat{x / l, y / l, z / l, w / l} : Quat{};
    }
    void normalize() { *this = normalized(); }
    Vec3 rotate(const Vec3& v) const {
        // v' = q * v * q^-1  (optimized)
        Vec3 qv{x, y, z};
        Vec3 t = qv.cross(v) * 2.0f;
        return v + t * w + qv.cross(t);
    }
    Vec3 axisX() const { return rotate({1, 0, 0}); }
    Vec3 axisY() const { return rotate({0, 1, 0}); }
    Vec3 axisZ() const { return rotate({0, 0, 1}); }

    static Quat identity() { return {}; }
    static Quat fromAxisAngle(const Vec3& axis, float angle) {
        Vec3 a = axis.normalized();
        float s = std::sin(angle * 0.5f);
        return {a.x * s, a.y * s, a.z * s, std::cos(angle * 0.5f)};
    }
    static Quat slerp(const Quat& a, const Quat& b, float t) {
        float d = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w;
        Quat e = b;
        if (d < 0) { e = {-b.x, -b.y, -b.z, -b.w}; d = -d; }
        if (d > 0.9995f) {
            // lerp + normalize fallback
            Quat r{a.x + (e.x - a.x) * t, a.y + (e.y - a.y) * t,
                   a.z + (e.z - a.z) * t, a.w + (e.w - a.w) * t};
            return r.normalized();
        }
        float th = std::acos(clampf(d, -1.0f, 1.0f));
        float sa = std::sin((1 - t) * th) / std::sin(th);
        float sb = std::sin(t * th) / std::sin(th);
        return Quat{a.x * sa + e.x * sb, a.y * sa + e.y * sb,
                    a.z * sa + e.z * sb, a.w * sa + e.w * sb};
    }
    // quaternion rotating unit vector `from` to unit vector `to`
    static Quat fromTo(const Vec3& from, const Vec3& to) {
        float d = from.dot(to);
        if (d > 0.99999f) return {};
        if (d < -0.99999f) {
            Vec3 axis = Vec3{1, 0, 0}.cross(from);
            if (axis.lengthSq() < 1e-8f) axis = Vec3{0, 1, 0}.cross(from);
            return fromAxisAngle(axis, PI);
        }
        Vec3 c = from.cross(to);
        Quat q{c.x, c.y, c.z, 1.0f + d};
        return q.normalized();
    }
};

// quaternion from orthonormal basis columns (rotation matrix columns)
inline Quat quatFromColumns(const Vec3& c0, const Vec3& c1, const Vec3& c2) {
    float m[9] = {c0.x, c1.x, c2.x,
                  c0.y, c1.y, c2.y,
                  c0.z, c1.z, c2.z};
    float tr = m[0] + m[4] + m[8];
    Quat q;
    if (tr > 0) {
        float S = sqrtf(tr + 1.0f) * 2.0f;
        q.w = 0.25f * S;
        q.x = (m[7] - m[5]) / S;
        q.y = (m[2] - m[6]) / S;
        q.z = (m[3] - m[1]) / S;
    } else if (m[0] > m[4] && m[0] > m[8]) {
        float S = sqrtf(1.0f + m[0] - m[4] - m[8]) * 2.0f;
        q.w = (m[7] - m[5]) / S;
        q.x = 0.25f * S;
        q.y = (m[1] + m[3]) / S;
        q.z = (m[2] + m[6]) / S;
    } else if (m[4] > m[8]) {
        float S = sqrtf(1.0f + m[4] - m[0] - m[8]) * 2.0f;
        q.w = (m[2] - m[6]) / S;
        q.x = (m[1] + m[3]) / S;
        q.y = 0.25f * S;
        q.z = (m[5] + m[7]) / S;
    } else {
        float S = sqrtf(1.0f + m[8] - m[0] - m[4]) * 2.0f;
        q.w = (m[3] - m[1]) / S;
        q.x = (m[2] + m[6]) / S;
        q.y = (m[5] + m[7]) / S;
        q.z = 0.25f * S;
    }
    return q.normalized();
}

struct Mat4 {
    // column-major (OpenGL convention): m[col*4 + row]
    float m[16] = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    static Mat4 identity() { return {}; }

    static Mat4 translate(const Vec3& t) {
        Mat4 r;
        r.m[12] = t.x; r.m[13] = t.y; r.m[14] = t.z;
        return r;
    }
    static Mat4 scale(const Vec3& s) {
        Mat4 r;
        r.m[0] = s.x; r.m[5] = s.y; r.m[10] = s.z;
        return r;
    }
    static Mat4 fromQuat(const Quat& q) {
        Mat4 r;
        float xx = q.x * q.x, yy = q.y * q.y, zz = q.z * q.z;
        float xy = q.x * q.y, xz = q.x * q.z, yz = q.y * q.z;
        float wx = q.w * q.x, wy = q.w * q.y, wz = q.w * q.z;
        r.m[0] = 1 - 2 * (yy + zz); r.m[1] = 2 * (xy + wz);     r.m[2] = 2 * (xz - wy);
        r.m[4] = 2 * (xy - wz);     r.m[5] = 1 - 2 * (xx + zz); r.m[6] = 2 * (yz + wx);
        r.m[8] = 2 * (xz + wy);     r.m[9] = 2 * (yz - wx);     r.m[10] = 1 - 2 * (xx + yy);
        return r;
    }
    static Mat4 trs(const Vec3& t, const Quat& r, const Vec3& s) {
        Mat4 m = fromQuat(r);
        m.m[0] *= s.x; m.m[1] *= s.x; m.m[2] *= s.x;
        m.m[4] *= s.y; m.m[5] *= s.y; m.m[6] *= s.y;
        m.m[8] *= s.z; m.m[9] *= s.z; m.m[10] *= s.z;
        m.m[12] = t.x; m.m[13] = t.y; m.m[14] = t.z;
        return m;
    }
    Mat4 operator*(const Mat4& o) const {
        Mat4 r;
        for (int c = 0; c < 4; c++) {
            for (int row = 0; row < 4; row++) {
                r.m[c * 4 + row] =
                    m[0 * 4 + row] * o.m[c * 4 + 0] +
                    m[1 * 4 + row] * o.m[c * 4 + 1] +
                    m[2 * 4 + row] * o.m[c * 4 + 2] +
                    m[3 * 4 + row] * o.m[c * 4 + 3];
            }
        }
        return r;
    }
    Vec3 transformPoint(const Vec3& p) const {
        return {
            m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12],
            m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
            m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14],
        };
    }
    Vec3 transformDir(const Vec3& p) const {
        return {
            m[0] * p.x + m[4] * p.y + m[8] * p.z,
            m[1] * p.x + m[5] * p.y + m[9] * p.z,
            m[2] * p.x + m[6] * p.y + m[10] * p.z,
        };
    }
    // rigid-ish inverse for TRS matrices (valid for node hierarchies with uniform-ish scale)
    Mat4 inverseRigid() const {
        // general 4x4 inverse for affine matrices (no projection)
        float inv[16];
        const float* a = m;
        inv[0] = a[5]*a[10]*a[15] - a[5]*a[11]*a[14] - a[9]*a[6]*a[15] + a[9]*a[7]*a[14] + a[13]*a[6]*a[11] - a[13]*a[7]*a[10];
        inv[4] = -a[4]*a[10]*a[15] + a[4]*a[11]*a[14] + a[8]*a[6]*a[15] - a[8]*a[7]*a[14] - a[12]*a[6]*a[11] + a[12]*a[7]*a[10];
        inv[8] = a[4]*a[9]*a[15] - a[4]*a[11]*a[13] - a[8]*a[5]*a[15] + a[8]*a[7]*a[13] + a[12]*a[5]*a[11] - a[12]*a[7]*a[9];
        inv[12] = -a[4]*a[9]*a[14] + a[4]*a[10]*a[13] + a[8]*a[5]*a[14] - a[8]*a[6]*a[13] - a[12]*a[5]*a[10] + a[12]*a[6]*a[9];
        inv[1] = -a[1]*a[10]*a[15] + a[1]*a[11]*a[14] + a[9]*a[2]*a[15] - a[9]*a[3]*a[14] - a[13]*a[2]*a[11] + a[13]*a[3]*a[10];
        inv[5] = a[0]*a[10]*a[15] - a[0]*a[11]*a[14] - a[8]*a[2]*a[15] + a[8]*a[3]*a[14] + a[12]*a[2]*a[11] - a[12]*a[3]*a[10];
        inv[9] = -a[0]*a[9]*a[15] + a[0]*a[11]*a[13] + a[8]*a[1]*a[15] - a[8]*a[3]*a[13] - a[12]*a[1]*a[11] + a[12]*a[3]*a[9];
        inv[13] = a[0]*a[9]*a[14] - a[0]*a[10]*a[13] - a[8]*a[1]*a[14] + a[8]*a[2]*a[13] + a[12]*a[1]*a[10] - a[12]*a[2]*a[9];
        inv[2] = a[1]*a[6]*a[15] - a[1]*a[7]*a[14] - a[5]*a[2]*a[15] + a[5]*a[3]*a[14] + a[13]*a[2]*a[7] - a[13]*a[3]*a[6];
        inv[6] = -a[0]*a[6]*a[15] + a[0]*a[7]*a[14] + a[4]*a[2]*a[15] - a[4]*a[3]*a[14] - a[12]*a[2]*a[7] + a[12]*a[3]*a[6];
        inv[10] = a[0]*a[5]*a[15] - a[0]*a[7]*a[13] - a[4]*a[1]*a[15] + a[4]*a[3]*a[13] + a[12]*a[1]*a[7] - a[12]*a[3]*a[5];
        inv[14] = -a[0]*a[5]*a[14] + a[0]*a[6]*a[13] + a[4]*a[1]*a[14] - a[4]*a[2]*a[13] - a[12]*a[1]*a[6] + a[12]*a[2]*a[5];
        inv[3] = -a[1]*a[6]*a[11] + a[1]*a[7]*a[10] + a[5]*a[2]*a[11] - a[5]*a[3]*a[10] - a[9]*a[2]*a[7] + a[9]*a[3]*a[6];
        inv[7] = a[0]*a[6]*a[11] - a[0]*a[7]*a[10] - a[4]*a[2]*a[11] + a[4]*a[3]*a[10] + a[8]*a[2]*a[7] - a[8]*a[3]*a[6];
        inv[11] = -a[0]*a[5]*a[11] + a[0]*a[7]*a[9] + a[4]*a[1]*a[11] - a[4]*a[3]*a[9] - a[8]*a[1]*a[7] + a[8]*a[3]*a[5];
        inv[15] = a[0]*a[5]*a[10] - a[0]*a[6]*a[9] - a[4]*a[1]*a[10] + a[4]*a[2]*a[9] + a[8]*a[1]*a[6] - a[8]*a[2]*a[5];
        float det = a[0]*inv[0] + a[1]*inv[4] + a[2]*inv[8] + a[3]*inv[12];
        Mat4 r;
        if (std::fabs(det) < 1e-12f) return r;
        det = 1.0f / det;
        for (int i = 0; i < 16; i++) r.m[i] = inv[i] * det;
        return r;
    }
    static Mat4 perspective(float fovyRad, float aspect, float znear, float zfar) {
        Mat4 r;
        float f = 1.0f / std::tan(fovyRad * 0.5f);
        r.m[0] = f / aspect;
        r.m[5] = f;
        r.m[10] = (zfar + znear) / (znear - zfar);
        r.m[11] = -1;
        r.m[14] = 2 * zfar * znear / (znear - zfar);
        r.m[15] = 0;
        return r;
    }
    static Mat4 lookAt(const Vec3& eye, const Vec3& center, const Vec3& up) {
        Vec3 f = (center - eye).normalized();
        Vec3 s = f.cross(up).normalized();
        Vec3 u = s.cross(f);
        Mat4 r;
        r.m[0] = s.x; r.m[4] = s.y; r.m[8] = s.z;
        r.m[1] = u.x; r.m[5] = u.y; r.m[9] = u.z;
        r.m[2] = -f.x; r.m[6] = -f.y; r.m[10] = -f.z;
        r.m[12] = -s.dot(eye);
        r.m[13] = -u.dot(eye);
        r.m[14] = f.dot(eye);
        return r;
    }
    Mat4 inverse() const {
        const float* a = m;
        float b00 = a[0]*a[5] - a[1]*a[4];
        float b01 = a[0]*a[6] - a[2]*a[4];
        float b02 = a[0]*a[7] - a[3]*a[4];
        float b03 = a[1]*a[6] - a[2]*a[5];
        float b04 = a[1]*a[7] - a[3]*a[5];
        float b05 = a[2]*a[7] - a[3]*a[6];
        float b06 = a[8]*a[13] - a[9]*a[12];
        float b07 = a[8]*a[14] - a[10]*a[12];
        float b08 = a[8]*a[15] - a[11]*a[12];
        float b09 = a[9]*a[14] - a[10]*a[13];
        float b10 = a[9]*a[15] - a[11]*a[13];
        float b11 = a[10]*a[15] - a[11]*a[14];
        float det = b00*b11 - b01*b10 + b02*b09 + b03*b08 - b04*b07 + b05*b06;
        if (fabsf(det) < 1e-12f) return identity();
        det = 1.0f / det;
        Mat4 r;
        r.m[0] = (a[5]*b11 - a[6]*b10 + a[7]*b09) * det;
        r.m[1] = (a[2]*b10 - a[1]*b11 - a[3]*b09) * det;
        r.m[2] = (a[13]*b05 - a[14]*b04 + a[15]*b03) * det;
        r.m[3] = (a[10]*b04 - a[9]*b05 - a[11]*b03) * det;
        r.m[4] = (a[6]*b08 - a[4]*b11 - a[7]*b07) * det;
        r.m[5] = (a[0]*b11 - a[2]*b08 + a[3]*b07) * det;
        r.m[6] = (a[14]*b02 - a[12]*b05 - a[15]*b01) * det;
        r.m[7] = (a[8]*b05 - a[10]*b02 + a[11]*b01) * det;
        r.m[8] = (a[4]*b10 - a[5]*b08 + a[7]*b06) * det;
        r.m[9] = (a[1]*b08 - a[0]*b10 - a[3]*b06) * det;
        r.m[10] = (a[12]*b04 - a[13]*b02 + a[15]*b00) * det;
        r.m[11] = (a[9]*b02 - a[8]*b04 - a[11]*b00) * det;
        r.m[12] = (a[5]*b07 - a[4]*b09 - a[6]*b06) * det;
        r.m[13] = (a[0]*b09 - a[1]*b07 + a[2]*b06) * det;
        r.m[14] = (a[13]*b01 - a[12]*b03 - a[14]*b00) * det;
        r.m[15] = (a[8]*b03 - a[9]*b01 + a[10]*b00) * det;
        return r;
    }
    const float* data() const { return m; }
};

struct Bounds {
    Vec3 minP{1e9f, 1e9f, 1e9f};
    Vec3 maxP{-1e9f, -1e9f, -1e9f};
    void expand(const Vec3& p) {
        minP.x = std::fmin(minP.x, p.x); minP.y = std::fmin(minP.y, p.y); minP.z = std::fmin(minP.z, p.z);
        maxP.x = std::fmax(maxP.x, p.x); maxP.y = std::fmax(maxP.y, p.y); maxP.z = std::fmax(maxP.z, p.z);
    }
    bool valid() const { return minP.x <= maxP.x; }
    Vec3 center() const { return (minP + maxP) * 0.5f; }
    Vec3 size() const { return maxP - minP; }
};

} // namespace rakan
