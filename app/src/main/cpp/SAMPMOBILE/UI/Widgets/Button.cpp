#include "Button.h"
#include "../ImGuiRenderer.h"
#include "../UISettings.h"
#include "../TouchHud/TouchHudTheme.h"

Button::Button(const std::string& caption, float font_size)
{
	m_callback = nullptr;
	m_pressCallback = nullptr;
	m_releaseCallback = nullptr;

	m_label = new Label(caption, ImColor(1.0f, 1.0f, 1.0f), false, font_size);
	this->addChild(m_label);

	m_color = UISettings::buttonColor();
	m_colorFocused = UISettings::buttonFocusedColor();
}

void Button::performLayout()
{
	float padding = UISettings::padding();

	m_label->performLayout();
	this->setSize(m_label->size() + ImVec2(padding * 2, padding / 2 * 2));

	m_label->setPosition((size() - m_label->size()) / 2);
}

void Button::draw(ImGuiRenderer* renderer)
{
	const float radius = ImMin(6.0f, ImMin(width(), height()) * 0.12f);
	renderer->drawRect(absolutePosition(), absolutePosition() + size(),
			focused() ? m_colorFocused : m_color, true, 1.0f, radius);

	// Outline
	renderer->drawRect(absolutePosition() + ImVec2(UISettings::outlineSize(), UISettings::outlineSize()),
			(absolutePosition() + size()) - ImVec2(UISettings::outlineSize(), UISettings::outlineSize()),
			ImColor(TouchHud::rgba(TouchHud::LauncherPalette::current().accent, focused() ? 0.95f : 0.48f)), false, UISettings::outlineSize(), radius);

	Widget::draw(renderer);
}

void Button::touchPushEvent()
{
	if (m_pressCallback) m_pressCallback();
}

void Button::touchPopEvent()
{
	if (m_callback) m_callback();
}

void Button::focuseEvent(bool focused)
{
	if (!focused && m_releaseCallback) m_releaseCallback();
}
