#pragma once
#include <cstdint>

namespace melee_input {
// GTA weapon IDs 0..15 are unarmed / melee (including tools and gifts).
// Parachute, projectiles, firearms and vehicle controls are not tap-gated.
constexpr bool isTapOnlyWeapon(uint8_t weapon) noexcept {
	return weapon <= 15;
}

// One accepted strike per logic frame, only for a real press edge.
// Repeated engine queries must not extend the network pulse or chain timer.
struct StrikeGate {
	bool consumed = false;
	void beginFrame() noexcept { consumed = false; }
	bool take(bool edge) noexcept {
		if (!edge || consumed) return false;
		consumed = true;
		return true;
	}
};
}
