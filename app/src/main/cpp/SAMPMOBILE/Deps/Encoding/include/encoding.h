#pragma once

#include <string>

class Encoding {
public:
	// Convert server codepage bytes -> UTF-8
	static std::string cp2utf(const std::string& s);
	// Convert UTF-8 -> server codepage bytes
	static std::string utf2cp(const std::string& s);
	// Like cp2utf, but for text drawn with the GTA font (textdraws, game text, menus).
	// With CP1251 it first decodes the "RusToGame" bytes that Russian servers send
	// for the PC Russian fonts.txd, so they show as Cyrillic instead of mojibake.
	static std::string gameText2utf(const std::string& s);

	static void setCharset(const std::string& cs);
	static const std::string& charset();
};
