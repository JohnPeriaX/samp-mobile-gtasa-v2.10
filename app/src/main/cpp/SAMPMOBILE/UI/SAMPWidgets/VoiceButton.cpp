#include "VoiceButton.h"
#include "../ImGuiRenderer.h"
#include "../UISettings.h"
#include "../TouchHud/TouchHudTheme.h"
#include "../../Game/Util.h"
#include "../../Settings.h"

VoiceButton::VoiceButton()
		: Button("VOICE", UISettings::fontSize() / 2)
{
	m_recording.store(false, std::memory_order_relaxed);
	m_texture_micro_on = LoadTextureFromTxd("samp", "voiceactive");
	m_texture_micro_off = LoadTextureFromTxd("samp", "voicepassive");
}

void VoiceButton::draw(ImGuiRenderer* renderer)
{
	if (!Settings::voice() || !Settings::voiceMicEnable()) {
		if (m_recording.load(std::memory_order_relaxed)) {
			setRecording(false);
		}
		return;
	}

	if (m_texture_micro_on && m_texture_micro_on->raster && m_texture_micro_off && m_texture_micro_off->raster) {
		const bool active = recording();
		const auto pal = TouchHud::LauncherPalette::current();
		const ImVec2 a = absolutePosition(), b = a + size();
		const float radius = ImMin(width(), height()) * 0.15f;
		// Keep the original texture and hitbox; only the active state gets a rim.
		renderer->drawImage(a, b, active ? m_texture_micro_on->raster : m_texture_micro_off->raster);
		if (active || focused()) {
			const ImVec2 inset(1.0f, 1.0f);
			renderer->drawRect(a + inset, b - inset,
				ImColor(TouchHud::rgba(active ? TouchHud::LauncherPalette::kDanger : pal.accentBright, 1.0f)), false, 2.0f, radius);
		}
	}
	else {
		Button::draw(renderer);
	}
}

void VoiceButton::touchPopEvent()
{
	if (Settings::voiceMicMode() == 0) {
		setRecording(false);
	}
}

void VoiceButton::focuseEvent(bool focused)
{
	if (!focused && Settings::voiceMicMode() == 0) {
		setRecording(false);
	}
}

void VoiceButton::touchPushEvent()
{
	if (!Settings::voice() || !Settings::voiceMicEnable()) {
		setRecording(false);
		return;
	}
	if (Settings::voiceMicMode() == 1) {
		setRecording(!m_recording.load(std::memory_order_relaxed));
	}
	else {
		setRecording(true);
	}
}

void VoiceButton::setRecording(bool recording)
{
	m_recording.store(recording, std::memory_order_release);
	this->setCaptionColor(recording ? ImColor(240, 85, 90) : ImColor(244, 242, 238));
}
