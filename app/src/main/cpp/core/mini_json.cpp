// mini_json.cpp
#include "mini_json.h"

#include <cstdlib>

namespace rakan {

const JsonValue& JsonValue::nullValue() {
    static JsonValue v;
    return v;
}
const std::string& JsonValue::empty() {
    static std::string s;
    return s;
}

std::vector<float> JsonValue::toFloatArray() const {
    std::vector<float> out;
    if (type == Array) {
        out.reserve(arr.size());
        for (const auto& v : arr) out.push_back((float)v.asNumber());
    }
    return out;
}
std::vector<int> JsonValue::toIntArray() const {
    std::vector<int> out;
    if (type == Array) {
        out.reserve(arr.size());
        for (const auto& v : arr) out.push_back(v.asInt());
    }
    return out;
}

namespace {

struct Parser {
    const std::string& s;
    size_t i = 0;
    bool ok = true;

    explicit Parser(const std::string& text) : s(text) {}

    void skipWs() {
        while (i < s.size()) {
            char c = s[i];
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++;
            else break;
        }
    }
    bool consume(char c) {
        skipWs();
        if (i < s.size() && s[i] == c) { i++; return true; }
        return false;
    }
    void expect(char c) {
        if (!consume(c)) ok = false;
    }

    void parseString(std::string& out) {
        // assumes opening quote consumed
        out.clear();
        while (i < s.size()) {
            char c = s[i++];
            if (c == '"') return;
            if (c == '\\') {
                if (i >= s.size()) { ok = false; return; }
                char e = s[i++];
                switch (e) {
                    case '"': out += '"'; break;
                    case '\\': out += '\\'; break;
                    case '/': out += '/'; break;
                    case 'b': out += '\b'; break;
                    case 'f': out += '\f'; break;
                    case 'n': out += '\n'; break;
                    case 'r': out += '\r'; break;
                    case 't': out += '\t'; break;
                    case 'u': {
                        if (i + 4 > s.size()) { ok = false; return; }
                        unsigned code = (unsigned)strtoul(s.substr(i, 4).c_str(), nullptr, 16);
                        i += 4;
                        // surrogate pair handling
                        if (code >= 0xD800 && code <= 0xDBFF && i + 6 <= s.size() && s[i] == '\\' && s[i + 1] == 'u') {
                            unsigned lo = (unsigned)strtoul(s.substr(i + 2, 4).c_str(), nullptr, 16);
                            if (lo >= 0xDC00 && lo <= 0xDFFF) {
                                code = 0x10000 + ((code - 0xD800) << 10) + (lo - 0xDC00);
                                i += 6;
                            }
                        }
                        // encode UTF-8
                        if (code < 0x80) out += (char)code;
                        else if (code < 0x800) {
                            out += (char)(0xC0 | (code >> 6));
                            out += (char)(0x80 | (code & 0x3F));
                        } else if (code < 0x10000) {
                            out += (char)(0xE0 | (code >> 12));
                            out += (char)(0x80 | ((code >> 6) & 0x3F));
                            out += (char)(0x80 | (code & 0x3F));
                        } else {
                            out += (char)(0xF0 | (code >> 18));
                            out += (char)(0x80 | ((code >> 12) & 0x3F));
                            out += (char)(0x80 | ((code >> 6) & 0x3F));
                            out += (char)(0x80 | (code & 0x3F));
                        }
                        break;
                    }
                    default: ok = false; return;
                }
            } else {
                out += c;
            }
        }
        ok = false;
    }

    void parseValue(JsonValue& out) {
        skipWs();
        if (i >= s.size()) { ok = false; return; }
        char c = s[i];
        if (c == '{') {
            i++;
            out.type = JsonValue::Object;
            skipWs();
            if (consume('}')) return;
            while (ok) {
                skipWs();
                if (i < s.size() && s[i] == '"') {
                    i++;
                    std::string key;
                    parseString(key);
                    if (!ok) return;
                    if (!consume(':')) { ok = false; return; }
                    JsonValue v;
                    parseValue(v);
                    if (!ok) return;
                    out.obj[key] = std::move(v);
                    if (consume(',')) continue;
                    if (consume('}')) return;
                    ok = false;
                    return;
                }
                ok = false;
                return;
            }
        } else if (c == '[') {
            i++;
            out.type = JsonValue::Array;
            skipWs();
            if (consume(']')) return;
            while (ok) {
                JsonValue v;
                parseValue(v);
                if (!ok) return;
                out.arr.push_back(std::move(v));
                if (consume(',')) continue;
                if (consume(']')) return;
                ok = false;
                return;
            }
        } else if (c == '"') {
            i++;
            out.type = JsonValue::String;
            parseString(out.str);
        } else if (c == 't' && s.compare(i, 4, "true") == 0) {
            i += 4;
            out.type = JsonValue::Bool;
            out.b = true;
        } else if (c == 'f' && s.compare(i, 5, "false") == 0) {
            i += 5;
            out.type = JsonValue::Bool;
            out.b = false;
        } else if (c == 'n' && s.compare(i, 4, "null") == 0) {
            i += 4;
            out.type = JsonValue::Null;
        } else if (c == '-' || (c >= '0' && c <= '9')) {
            const char* begin = s.c_str() + i;
            char* end = nullptr;
            double val = strtod(begin, &end);
            if (end == begin) { ok = false; return; }
            i += (size_t)(end - begin);
            out.type = JsonValue::Number;
            out.num = val;
        } else {
            ok = false;
        }
    }
};

} // namespace

bool jsonParse(const std::string& text, JsonValue& out) {
    Parser p(text);
    p.parseValue(out);
    return p.ok;
}

} // namespace rakan
