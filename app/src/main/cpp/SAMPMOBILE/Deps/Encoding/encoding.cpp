#include "include/encoding.h"

#include <spdlog/spdlog.h>
#include <iconv.h>
#include <cstring>
#include <mutex>
#include <stdexcept>

// Server codepage used for decoding (cp2utf) and encoding (utf2cp).
// Default is GBK so that Chinese servers display correctly out of the box.
// Can be changed at runtime via Encoding::setCharset (e.g. "CP1251", "GBK", "BIG5").
static std::mutex g_charsetMutex;
static std::string g_charset = "GBK";

void Encoding::setCharset(const std::string& cs)
{
	if (!cs.empty()) {
		std::lock_guard<std::mutex> lock(g_charsetMutex);
		g_charset = cs;
	}
}

const std::string& Encoding::charset()
{
	std::lock_guard<std::mutex> lock(g_charsetMutex);
	return g_charset;
}

namespace {
struct CachedIconv {
	iconv_t cd = reinterpret_cast<iconv_t>(-1);
	std::string to;
	std::string from;

	~CachedIconv()
	{
		if (cd != reinterpret_cast<iconv_t>(-1)) {
			iconv_close(cd);
		}
	}

	iconv_t get(const char* wantTo, const char* wantFrom)
	{
		if (cd != reinterpret_cast<iconv_t>(-1) && to == wantTo && from == wantFrom) {
			// Reset multibyte shift state before reuse
			iconv(cd, nullptr, nullptr, nullptr, nullptr);
			return cd;
		}
		if (cd != reinterpret_cast<iconv_t>(-1)) {
			iconv_close(cd);
		}
		cd = iconv_open(wantTo, wantFrom);
		if (cd != reinterpret_cast<iconv_t>(-1)) {
			to = wantTo;
			from = wantFrom;
		}
		else {
			to.clear();
			from.clear();
		}
		return cd;
	}
};

bool is_pure_ascii(const std::string& s)
{
	for (unsigned char c : s) {
		if (c >= 0x80) return false;
	}
	return true;
}
} // namespace

static std::string iconv_convert(const std::string& s, const char* to, const char* from, CachedIconv& cache)
{
	iconv_t cd = cache.get(to, from);
	if (cd == reinterpret_cast<iconv_t>(-1)) {
		spdlog::error("iconv_open failed ({} -> {}): {}", from, to, strerror(errno));
		return s;
	}

	std::string out;
	out.resize(s.size() * 4 + 4);
	char* inbuf = const_cast<char*>(s.data());
	char* outbuf = out.data();
	size_t inbytesleft = s.size();
	size_t outbytesleft = out.size();
	size_t res = iconv(cd, &inbuf, &inbytesleft, &outbuf, &outbytesleft);
	if (res == static_cast<size_t>(-1)) {
		spdlog::error("iconv failed ({} -> {}): {}", from, to, strerror(errno));
		return s;
	}
	out.resize(out.size() - outbytesleft);
	return out;
}

// Strict UTF-8 validation: rejects overlong forms, surrogates and
// out-of-range codepoints. Some servers send UTF-8 directly regardless
// of the configured legacy charset, so valid UTF-8 is passed through
// untouched instead of being double-converted into mojibake.
static bool is_valid_utf8(const std::string& s)
{
	size_t i = 0, n = s.size();
	while (i < n) {
		unsigned char c = (unsigned char) s[i];
		size_t len;
		uint32_t cp;
		if (c < 0x80) { ++i; continue; }
		else if (c < 0xC2) return false;              // stray continuation / overlong
		else if (c < 0xE0) { len = 2; cp = c & 0x1F; }
		else if (c < 0xF0) { len = 3; cp = c & 0x0F; }
		else if (c < 0xF5) { len = 4; cp = c & 0x07; }
		else return false;
		if (i + len > n) return false;
		for (size_t j = 1; j < len; ++j) {
			unsigned char t = (unsigned char) s[i + j];
			if ((t & 0xC0) != 0x80) return false;
			cp = (cp << 6) | (t & 0x3F);
		}
		if ((len == 3 && cp < 0x800) || (len == 4 && cp < 0x10000)) return false; // overlong
		if (cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF)) return false;        // invalid
		i += len;
	}
	return true;
}

std::string Encoding::cp2utf(const std::string& s)
{
	if (s.empty() || is_pure_ascii(s)) return s;
	if (is_valid_utf8(s)) return s;

	std::string cs;
	{
		std::lock_guard<std::mutex> lock(g_charsetMutex);
		cs = g_charset;
	}
	thread_local CachedIconv s_cp2utfCache;
	if (cs == "UTF-8" || cs == "utf8") {
		return iconv_convert(s, "UTF-8", "GBK", s_cp2utfCache);
	}
	return iconv_convert(s, "UTF-8", cs.c_str(), s_cp2utfCache);
}

std::string Encoding::utf2cp(const std::string& s)
{
	if (s.empty() || is_pure_ascii(s)) return s;

	std::string cs;
	{
		std::lock_guard<std::mutex> lock(g_charsetMutex);
		cs = g_charset;
	}
	if (cs == "UTF-8" || cs == "utf8") return s;
	thread_local CachedIconv s_utf2cpCache;
	return iconv_convert(s, cs.c_str(), "UTF-8", s_utf2cpCache);
}

namespace {
// RusToGame byte -> CP1251 Cyrillic byte (0 = keep as is). Ambiguous source pairs
// (И/Й, Ш/Щ, ш/щ, Ф/ф) decode to the more frequent letter.
unsigned char RusGameToCp1251(unsigned char c)
{
	switch (c) {
		case 0x80: return 0xC1; // Б
		case 0x81: return 0xF4; // ф
		case 0x82: return 0xC3; // Г
		case 0x83: return 0xC4; // Д
		case 0x84: return 0xC6; // Ж
		case 0x85: return 0xC8; // И
		case 0x87: return 0xCB; // Л
		case 0x88: return 0xC7; // З
		case 0x89: return 0xD6; // Ц
		case 0x8B: return 0xC2; // В
		case 0x8C: return 0xCF; // П
		case 0x8D: return 0xD7; // Ч
		case 0x8E: return 0xD8; // Ш
		case 0x8F: return 0xD2; // Т
		case 0x90: return 0xFA; // ъ
		case 0x91: return 0xDB; // Ы
		case 0x92: return 0xDC; // Ь
		case 0x93: return 0xDD; // Э
		case 0x94: return 0xDE; // Ю
		case 0x95: return 0xDF; // Я
		case 0x97: return 0xE1; // б
		case 0x99: return 0xE3; // г
		case 0x9A: return 0xE4; // д
		case 0x9B: return 0xE6; // ж
		case 0x9C: return 0xE8; // и
		case 0x9D: return 0xE9; // й
		case 0x9E: return 0xEB; // л
		case 0x9F: return 0xE7; // з
		case 0xA1: return 0xFB; // ы
		case 0xA2: return 0xE2; // в
		case 0xA3: return 0xEF; // п
		case 0xA4: return 0xF7; // ч
		case 0xA5: return 0xF8; // ш
		case 0xA6: return 0xF2; // т
		case 0xA7: return 0xDA; // Ъ
		case 0xA9: return 0xFC; // ь
		case 0xAA: return 0xFD; // э
		case 0xAB: return 0xFE; // ю
		case 0xAC: return 0xFF; // я
		case 0xAE: return 0xED; // н
		case 0xAF: return 0xEC; // м
		default: return 0;
	}
}

bool IsLetterByte(unsigned char c)
{
	return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c >= 0x80;
}
} // namespace

std::string Encoding::gameText2utf(const std::string& s)
{
	if (s.empty() || is_pure_ascii(s) || charset() != "CP1251" || is_valid_utf8(s)) return cp2utf(s);

	std::string decoded(s);
	for (size_t i = 0; i < decoded.size(); ++i) {
		unsigned char c = static_cast<unsigned char>(decoded[i]);
		if (unsigned char mapped = RusGameToCp1251(c)) {
			decoded[i] = static_cast<char>(mapped);
		}
		// RusToGame writes "ц" as '$': only inside a Cyrillic word, so "$100" stays money.
		else if (c == '$' && i > 0 && i + 1 < decoded.size()
				 && static_cast<unsigned char>(decoded[i - 1]) >= 0xC0
				 && IsLetterByte(static_cast<unsigned char>(decoded[i + 1]))) {
			decoded[i] = static_cast<char>(0xF6);
		}
	}
	return cp2utf(decoded);
}
