#pragma once

#include "Settings.h"

// Keeps all alternatives as string literals so printf format-security checking still works.
#define L10N(en, zhText, ruText) (l10n::ru() ? (ruText) : l10n::zh() ? (zhText) : (en))

namespace l10n {

inline bool zh()
{
	return Settings::chineseLanguage();
}

inline bool ru()
{
	return Settings::russianLanguage();
}

inline const char* tr(const char* en, const char* zhText, const char* ruText)
{
	return ru() ? ruText : zh() ? zhText : en;
}

inline const char* onOff(bool enabled)
{
	return ru() ? (enabled ? "ВКЛ" : "ВЫКЛ") : zh() ? (enabled ? "开启" : "关闭") : (enabled ? "ON" : "OFF");
}

inline const char* onOffTitle(bool enabled)
{
	return ru() ? (enabled ? "Вкл" : "Выкл") : zh() ? (enabled ? "开启" : "关闭") : (enabled ? "On" : "Off");
}

} // namespace l10n
