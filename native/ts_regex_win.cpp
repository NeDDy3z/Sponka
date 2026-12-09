// regex_matches for ts_jni.c on Windows, with the POSIX extended syntax regcomp gets elsewhere.
#include <cstdint>
#include <regex>
#include <string>

extern "C" bool regex_matches(const char *pattern, uint32_t plen, const char *s, uint32_t slen) {
    try {
        const std::regex re(pattern, plen, std::regex::extended | std::regex::nosubs);
        return std::regex_search(s, s + slen, re);
    } catch (const std::regex_error &) {
        return false;
    }
}
