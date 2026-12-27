#pragma once

#include "../UI/TouchHud/TouchHudCore.h"

#include <cstdint>
#include <string>
#include <vector>

// Physical gamepad (DualShock 4 style) -> the same per-frame control output the touch HUD produces.
// Layout is "state x button -> action" (GTA V style by default), overridable from SAMP/gamepad.json.
namespace GamepadInput {

enum class Button : uint8_t {
	Cross = 0, Circle, Square, Triangle,
	L1, R1, L2, R2, L3, R3,
	Share, Options, Touchpad,
	DpadUp, DpadDown, DpadLeft, DpadRight,
	PS, // bind modifier: PS + button = bind, PS alone = binds window
	Count
};

enum class State : uint8_t {
	OnFoot = 0, Car, Bike, Plane, Heli, Boat, Passenger,
	Count
};

enum class Action : uint8_t {
	None = 0,
	Sprint, Jump, EnterVehicle, Action, Aim, Fire, WeaponPrev, WeaponNext, Crouch, LookBehind,
	Accelerate, Brake, Handbrake, Horn, ExitVehicle, VehicleFire, VehicleAction, Submission,
	RudderLeft, RudderRight, DriveBy,
	Yes, No, CtrlBack, Scoreboard, Menu, Walk, CameraView,
	Count
};

// Share + button -> chat command or a keyboard key, limited to player states and optionally one server.
struct Bind {
	Button button = Button::Cross;
	uint8_t states = 0x7F;  // bit per State; all bits = everywhere
	std::string server;     // "" = every server, else "ip:port"
	bool isKey = false;
	bool isPanel = false;   // opens the quick commands panel (Java)
	std::string command;    // UTF-8 chat command or text
	int keyCode = 0;        // Android key code with a TouchHud::applyVirtualKey meaning
};
constexpr uint8_t kAllStates = 0x7F;

// JNI thread
void onButton(int button, bool isDown);
void onAxes(float leftX, float leftY, float rightX, float rightY, float l2, float r2);

// GameMain thread
void loadLayout();
void apply(touch_hud::TouchHudCore::FrameOutput& frame, const touch_hud::ContextCapabilities& caps, float screenH);
bool isActive();      // gamepad used recently and not superseded by a screen touch
bool aimIsHeld();     // L2-style hold aim, independent of the touch aim toggle preference
void onScreenTouched();

State currentState();
std::string currentServer();
Action actionFor(State state, Button button);
void swapButtons(State state, Button first, Button second);
void resetLayout();
std::vector<Bind> getBinds();
void setBinds(const std::vector<Bind>& binds);
void saveConfig();
const char* actionKey(Action action);
const char* buttonKey(Button button);
const char* stateKey(State state);

} // namespace GamepadInput
