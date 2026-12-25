#pragma once

#include <cstdint>
#include <list>
#include "../Widget.h"

struct DeathWindowStruct {
	std::string playerName;
	unsigned int playercolor;
	std::string killerName;
	unsigned int killercolor;
	uint8_t reason;
	std::string cachedCharset;
	std::string decodedPlayerName;
	std::string decodedKillerName;
	bool namesDecoded = false;
};

class DeathWindow : public Widget {
public:
	DeathWindow();
	~DeathWindow() override;

	void record(const char* playername, unsigned int playercolor, const char* killername, unsigned int killercolor, uint8_t reason);

	virtual void draw(ImGuiRenderer* renderer) override;

	static const char* spriteIDForWeapon(uint8_t byteWeaponID);

private:
	std::list<DeathWindowStruct*> m_pDeathWindow;
};
