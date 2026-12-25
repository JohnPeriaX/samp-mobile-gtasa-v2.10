#pragma once

#include <atomic>
#include <cstdint>

// Only event delivery increments this epoch. Each game/render consumer keeps
// its own last-seen value, so no consumer can accidentally swallow a resume.
namespace resume_frame {
// Low bit is the delivered pause state; upper bits identify the transition.
// Publish both atomically so a frame crossing pause/resume cannot be counted.
inline std::atomic<uint32_t> g_epoch{0};
inline void notifyTransition(bool paused) noexcept {
	const uint32_t old = g_epoch.load(std::memory_order_relaxed);
	g_epoch.store(((old & ~1u) + 2u) | (paused ? 1u : 0u), std::memory_order_release);
}
inline uint32_t epoch() noexcept {
	return g_epoch.load(std::memory_order_acquire);
}
inline bool isPaused(uint32_t state) noexcept { return (state & 1u) != 0; }
}
