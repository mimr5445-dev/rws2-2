// mini_json.h — tiny JSON DOM parser (objects/arrays/strings/numbers/bools/null)
#pragma once
#include <map>
#include <memory>
#include <string>
#include <vector>

namespace rakan {

struct JsonValue {
    enum Type { Null, Bool, Number, String, Array, Object };
    Type type = Null;
    bool b = false;
    double num = 0;
    std::string str;
    std::vector<JsonValue> arr;
    std::map<std::string, JsonValue> obj;

    bool isNull() const { return type == Null; }
    bool isNumber() const { return type == Number; }
    bool isString() const { return type == String; }
    bool isArray() const { return type == Array; }
    bool isObject() const { return type == Object; }

    // accessors with defaults
    double asNumber(double def = 0) const { return type == Number ? num : def; }
    float asFloat(float def = 0) const { return type == Number ? (float)num : def; }
    int asInt(int def = 0) const { return type == Number ? (int)num : def; }
    bool asBool(bool def = false) const { return type == Bool ? b : def; }
    const std::string& asString() const { return type == String ? str : empty(); }

    const JsonValue* find(const std::string& key) const {
        if (type != Object) return nullptr;
        auto it = obj.find(key);
        return it == obj.end() ? nullptr : &it->second;
    }
    const JsonValue& get(const std::string& key) const {
        const JsonValue* v = find(key);
        return v ? *v : nullValue();
    }
    // number array helpers (glTF accessors etc.)
    std::vector<float> toFloatArray() const;
    std::vector<int> toIntArray() const;

    static const JsonValue& nullValue();
    static const std::string& empty();
};

// Parse UTF-8 JSON text. Returns false on syntax error (out stays partial).
bool jsonParse(const std::string& text, JsonValue& out);

} // namespace rakan
