#include "SplashScreen.h"
#include "../UI.h"
#include "../UISettings.h"
#include "../TouchHud/TouchHudTheme.h"
#include "../Widgets/Image.h"
#include "../Widgets/ProgressBar.h"
#include <cstdio>
#include <cmath>
#include <cstring>

SplashScreen::SplashScreen()
{
	int x = rand() % 2;
	switch (x) {
		case 0: m_logo = new Image("menu", "menu_adjback");
			break;

		case 1: m_logo = new Image("menu", "menu_adjback2");
			break;
	}

	this->addChild(m_logo);

	const auto pal = TouchHud::LauncherPalette::current();
	m_progressBar = new ProgressBar(ImColor(35, 34, 39, 245), ImColor(TouchHud::rgba(pal.accent, 1.0f)), false);
	this->addChild(m_progressBar);
}

void SplashScreen::performLayout()
{
	m_logo->setFixedSize(UISettings::splashscreenLogoSize());
	m_logo->setPosition(UISettings::splashscreenLogoPos());

	m_progressBar->setFixedSize(UISettings::splashscreenPBarSize());
	m_progressBar->setPosition(UISettings::splashscreenPBarPos());
}

void SplashScreen::draw(ImGuiRenderer* renderer)
{
	// background
	renderer->drawRect(absolutePosition(), absolutePosition() + size(), ImColor(0.0f, 0.0f, 0.0f), true);
	// logo
	m_logo->draw(renderer);
	// Compact status panel behind the existing progress track; no new texture.
	const auto pal = TouchHud::LauncherPalette::current();
	const ImVec2 a = m_progressBar->absolutePosition(), b = a + m_progressBar->size();
	const float font = UISettings::fontSize() * 0.42f;
	const float pad = ImMax(4.0f, font * 0.45f);
	renderer->drawRect(ImVec2(a.x - pad, a.y - font - pad * 2), ImVec2(b.x + pad, b.y + pad),
		ImColor(TouchHud::rgba(TouchHud::LauncherPalette::kBgDeep, 0.88f)), true, 1.0f, pad);
	const float v = m_progressBar->value();
	char label[32];
	std::snprintf(label, sizeof(label), "%d%%", std::isfinite(v) ? static_cast<int>(ImClamp(v, 0.0f, 1.0f) * 100.0f) : 0);
	renderer->drawText(ImVec2(a.x, a.y - font - pad), ImColor(TouchHud::rgba(TouchHud::LauncherPalette::kTextPrimary, 1.0f)), "SA-MP", false, font);
	const float labelWidth = renderer->calculateTextSizeRange(label, label + std::strlen(label), font).x;
	renderer->drawText(ImVec2(b.x - labelWidth, a.y - font - pad), ImColor(TouchHud::rgba(pal.accentBright, 1.0f)), label, false, font);
	m_progressBar->draw(renderer);
}