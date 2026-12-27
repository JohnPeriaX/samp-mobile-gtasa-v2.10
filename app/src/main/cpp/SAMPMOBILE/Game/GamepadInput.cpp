#include "GamepadInput.h"

#include "../Client.h"
#include "../Settings.h"
#include "../Java/Java.h"
#include "../UI/TouchHud/TouchHud.h"
#include "Common.h"
#include "Game.h"
#include "Pad.h"
#include "PlayerPed.h"
#include "Util.h"

#include <rapidjson/document.h>
#include <rapidjson/prettywriter.h>
#include <rapidjson/stringbuffer.h>
#include <spdlog/spdlog.h>

#include <algorithm>
#include <array>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <string>

namespace GamepadInput {

namespace {

constexpr int kButtons = static_cast<int>(Button::Count);
constexpr int kStates = static_cast<int>(State::Count);
constexpr int kActions = static_cast<int>(Action::Count);
constexpr float kStickDeadzone = 0.12f;
constexpr float kTriggerDeadzone = 0.04f;
constexpr float kLookPixelsPerSecond = 1500.0f; // right stick fully deflected, before the HUD look sensitivity
constexpr uint64_t kPassengerHoldMs = 400;       // hold Triangle on foot -> enter as passenger (G)
constexpr uint64_t kShareTapMs = 400;            // Share released sooner, with nothing pressed meanwhile = tap
constexpr uint64_t kOptionsHoldMs = 700;         // hold Options = open/close the gamepad window

const char* const kButtonKeys[kButtons] = {
	"cross", "circle", "square", "triangle", "l1", "r1", "l2", "r2", "l3", "r3",
	"share", "options", "touchpad", "dpad_up", "dpad_down", "dpad_left", "dpad_right", "ps",
};
const char* const kStateKeys[kStates] = { "onfoot", "car", "bike", "plane", "heli", "boat", "passenger" };
const char* const kActionKeys[kActions] = {
	"none",
	"sprint", "jump", "enter_vehicle", "action", "aim", "fire", "weapon_prev", "weapon_next", "crouch", "look_behind",
	"accelerate", "brake", "handbrake", "horn", "exit_vehicle", "vehicle_fire", "vehicle_action", "submission",
	"rudder_left", "rudder_right", "drive_by",
	"yes", "no", "ctrl_back", "scoreboard", "menu", "walk", "camera_view",
};

using Layout = std::array<std::array<Action, kButtons>, kStates>;

void setCommon(std::array<Action, kButtons>& row)
{
	row[static_cast<int>(Button::DpadUp)] = Action::Yes;
	row[static_cast<int>(Button::DpadDown)] = Action::No;
	row[static_cast<int>(Button::DpadLeft)] = Action::CtrlBack;
	row[static_cast<int>(Button::Touchpad)] = Action::Scoreboard;
	row[static_cast<int>(Button::Options)] = Action::Menu;
	row[static_cast<int>(Button::Share)] = Action::CameraView; // tap = view, long = TAB
}

void setVehicleBase(std::array<Action, kButtons>& row)
{
	row[static_cast<int>(Button::R2)] = Action::Accelerate;
	row[static_cast<int>(Button::L2)] = Action::Brake;
	row[static_cast<int>(Button::Triangle)] = Action::ExitVehicle;
	row[static_cast<int>(Button::R3)] = Action::LookBehind;
}

// Agreed GTA V style layout, see docs/CONTROLS.md "Согласованная раскладка".
Layout defaultLayout()
{
	Layout layout{};
	for (auto& row : layout) {
		row.fill(Action::None);
		setCommon(row);
	}
	auto& onFoot = layout[static_cast<int>(State::OnFoot)];
	onFoot[static_cast<int>(Button::Cross)] = Action::Sprint;
	onFoot[static_cast<int>(Button::Square)] = Action::Jump;
	onFoot[static_cast<int>(Button::Triangle)] = Action::EnterVehicle;
	onFoot[static_cast<int>(Button::Circle)] = Action::Action;
	onFoot[static_cast<int>(Button::L2)] = Action::Aim;
	onFoot[static_cast<int>(Button::R2)] = Action::Fire;
	onFoot[static_cast<int>(Button::L1)] = Action::WeaponPrev;
	onFoot[static_cast<int>(Button::R1)] = Action::WeaponNext;
	onFoot[static_cast<int>(Button::L3)] = Action::Crouch;
	onFoot[static_cast<int>(Button::R3)] = Action::LookBehind;

	for (State state : { State::Car, State::Bike }) {
		auto& row = layout[static_cast<int>(state)];
		setVehicleBase(row);
		row[static_cast<int>(Button::R1)] = Action::Handbrake;
		row[static_cast<int>(Button::L3)] = Action::Horn;
		row[static_cast<int>(Button::L1)] = Action::VehicleFire;
		row[static_cast<int>(Button::Circle)] = Action::VehicleAction;
		row[static_cast<int>(Button::Square)] = Action::Submission;
		// Q / E: look left / right; held with L1 (vehicle weapon) the driver shoots to the side, as on PC.
		// H is the horn in a vehicle, already on L3, and stays in the RP strip.
		row[static_cast<int>(Button::DpadLeft)] = Action::RudderLeft;
		row[static_cast<int>(Button::DpadRight)] = Action::RudderRight;
	}
	layout[static_cast<int>(State::Bike)][static_cast<int>(Button::Cross)] = Action::Accelerate;

	for (State state : { State::Plane, State::Heli }) {
		auto& row = layout[static_cast<int>(state)];
		setVehicleBase(row);
		row[static_cast<int>(Button::L1)] = Action::RudderLeft;
		row[static_cast<int>(Button::R1)] = Action::RudderRight;
		row[static_cast<int>(Button::Circle)] = Action::VehicleFire;
	}
	layout[static_cast<int>(State::Plane)][static_cast<int>(Button::L3)] = Action::Submission;
	layout[static_cast<int>(State::Heli)][static_cast<int>(Button::Square)] = Action::Submission;

	auto& boat = layout[static_cast<int>(State::Boat)];
	setVehicleBase(boat);
	boat[static_cast<int>(Button::R1)] = Action::Handbrake;
	boat[static_cast<int>(Button::Circle)] = Action::VehicleFire;
	boat[static_cast<int>(Button::L3)] = Action::Horn;

	auto& passenger = layout[static_cast<int>(State::Passenger)];
	passenger[static_cast<int>(Button::Triangle)] = Action::ExitVehicle;
	passenger[static_cast<int>(Button::L2)] = Action::DriveBy;
	passenger[static_cast<int>(Button::R2)] = Action::Fire;
	passenger[static_cast<int>(Button::L1)] = Action::WeaponPrev;
	passenger[static_cast<int>(Button::R1)] = Action::WeaponNext;
	return layout;
}

struct Input {
	std::array<bool, kButtons> held{};
	std::array<bool, kButtons> pressedSinceFrame{};
	std::array<bool, kButtons> releasedSinceFrame{};
	float leftX = 0.0f, leftY = 0.0f, rightX = 0.0f, rightY = 0.0f, l2 = 0.0f, r2 = 0.0f;
	uint64_t lastUseMs = 0;
	uint64_t lastTouchMs = 0;
};

std::mutex g_inputMutex;
Input g_input;
std::mutex g_configMutex; // g_layout, g_binds: game thread and the overlay
Layout g_layout = defaultLayout();
std::vector<Bind> g_binds;
State g_state = State::OnFoot;
bool g_aimHeld = false;
uint64_t g_lastFrameMs = 0;
uint64_t g_trianglePressMs = 0;
bool g_trianglePassengerSent = false;
uint64_t g_sharePressMs = 0;
bool g_shareCombined = false; // Share release that must not act (the gamepad window was open)
bool g_psCombined = false;    // another button went down while PS was held (a bind)
bool g_psHeldNow = false;
uint64_t g_optionsPressMs = 0;
bool g_optionsHoldFired = false;
std::array<Action, kButtons> g_heldAction{}; // action a held button started, so a state change cannot strand it
std::array<int, kButtons> g_bindKeyHeld{};    // key code a bind pressed on this button, released with it

uint64_t nowMs()
{
	return static_cast<uint64_t>(std::chrono::duration_cast<std::chrono::milliseconds>(
		std::chrono::steady_clock::now().time_since_epoch()).count());
}

float deadzone(float value, float zone)
{
	const float magnitude = std::fabs(value);
	if (magnitude <= zone) return 0.0f;
	return std::copysign((magnitude - zone) / (1.0f - zone), value);
}

int16_t toPadAxis(float value)
{
	return static_cast<int16_t>(std::lround(std::clamp(value, -1.0f, 1.0f) * 128.0f));
}

State detectState()
{
	CPlayerPed* ped = pGame ? pGame->FindPlayerPed() : nullptr;
	if (!ped || !ped->IsInVehicle()) return State::OnFoot;
	if (ped->IsAPassenger()) return State::Passenger;
	sa::CVehicle* vehicle = ped->GetGtaVehicle();
	switch (vehicle ? GetVehicleSubtype(vehicle) : VEHICLE_SUBTYPE_CAR) {
		case VEHICLE_SUBTYPE_BIKE:
		case VEHICLE_SUBTYPE_PUSHBIKE: return State::Bike;
		case VEHICLE_SUBTYPE_PLANE: return State::Plane;
		case VEHICLE_SUBTYPE_HELI: return State::Heli;
		case VEHICLE_SUBTYPE_BOAT: return State::Boat;
		default: return State::Car;
	}
}

std::string layoutPath()
{
	const char* gameDir = Client::gameDir();
	if (!gameDir || !gameDir[0]) return {};
	std::string base(gameDir);
	if (base.back() != '/') base.push_back('/');
	return base + "SAMP/gamepad.json";
}

int indexOf(const char* const* keys, int count, const char* key)
{
	for (int i = 0; i < count; ++i) {
		if (std::strcmp(keys[i], key) == 0) return i;
	}
	return -1;
}

void setKey(touch_hud::TouchHudCore::FrameOutput& frame, touch_hud::SampKey key, ePadKeys padKey)
{
	frame.activeKeyMask |= touch_hud::keyBit(key);
	LocalPlayerKeys.bKeys[padKey] = true;
}

// Keyboard key codes whose existing TouchHud handling is exactly the wanted action (incl. sync bits & edge cases).
int virtualKeyFor(Action action)
{
	switch (action) {
		case Action::EnterVehicle:
		case Action::ExitVehicle: return 34;  // F
		case Action::Submission: return 9;    // 2 (also toggles plane landing gear)
		case Action::Yes: return 53;          // Y
		case Action::No: return 42;           // N
		case Action::CtrlBack: return 36;     // H
		case Action::Scoreboard: return 61;   // TAB
		case Action::Menu: return 111;        // ESC
		case Action::Crouch: return 31;       // C
		default: return 0;
	}
}

// Called with g_configMutex held.
void onButtonEdge(Button button, bool isDown, State state, touch_hud::TouchHudCore::FrameOutput& frame, uint64_t now)
{
	const int index = static_cast<int>(button);
	Action action = isDown ? g_layout[static_cast<int>(state)][index] : g_heldAction[index];
	if (isDown) g_heldAction[index] = action;

	if (button == Button::Options) {
		if (!isDown && !g_optionsHoldFired && g_java) {
			g_java->gamepadEscape(); // tap = ESC like on a PC (top window, else pause menu); a hold opens the gamepad window
		}
		return;
	}

	if (button == Button::PS) {
		if (isDown) g_psCombined = false;
		else if (!g_psCombined && g_java) g_java->showGamepadEditor(kStates, currentServer()); // PS alone = binds tab
		return;
	}

	if (button == Button::Share) {
		if (isDown) {
			g_sharePressMs = now;
			g_shareCombined = false;
		}
		else if (!g_shareCombined && action == Action::CameraView) {
			if (now - g_sharePressMs < kShareTapMs) {
				frame.camZoomJustPressed = true;
			}
			else {
				TouchHud::applyVirtualKey(61, true); // long Share alone = TAB
				TouchHud::applyVirtualKey(61, false);
			}
		}
		return;
	}

	if (!isDown && g_bindKeyHeld[index]) {
		TouchHud::applyVirtualKey(g_bindKeyHeld[index], false);
		g_bindKeyHeld[index] = 0;
		return;
	}
	if (isDown && g_psHeldNow) {
		// Share + button = bind; the button's own action is skipped even without a bind.
		g_psCombined = true;
		g_heldAction[index] = Action::None;
		const std::string server = currentServer();
		spdlog::info("gamepad: PS + {} in state {} on {}", kButtonKeys[index], kStateKeys[static_cast<int>(state)], server);
		for (const Bind& bind : g_binds) {
			if (bind.button != button || !(bind.states & (1u << static_cast<int>(state)))) continue;
			if (!bind.server.empty() && bind.server != server) continue;
			spdlog::info("gamepad: bind fires {}", bind.isKey ? std::to_string(bind.keyCode) : bind.command);
			if (bind.isKey) {
				TouchHud::applyVirtualKey(bind.keyCode, true);
				g_bindKeyHeld[index] = bind.keyCode;
			}
			else if (bind.isPanel) {
				if (g_java) g_java->showQuickCommands();
			}
			else if (!bind.command.empty()) {
				frame.pendingCommands.push_back(bind.command);
			}
			break;
		}
		return;
	}

	// On foot Triangle: tap = enter as driver (F), hold = enter as passenger (G).
	if (action == Action::EnterVehicle && state == State::OnFoot) {
		if (isDown) {
			g_trianglePressMs = now;
			g_trianglePassengerSent = false;
		}
		else if (!g_trianglePassengerSent) {
			TouchHud::applyVirtualKey(34, true);
			TouchHud::applyVirtualKey(34, false);
		}
		return;
	}

	if (const int key = virtualKeyFor(action)) {
		TouchHud::applyVirtualKey(key, isDown);
		return;
	}
	if (!isDown) return;
	switch (action) {
		case Action::Jump: frame.jumpJustPressed = true; break;
		case Action::Fire: frame.fireJustPressed = true; break;
		case Action::WeaponPrev: frame.weaponPrevJustPressed = true; break;
		case Action::WeaponNext: frame.weaponNextJustPressed = true; break;
		case Action::DriveBy: frame.driveByToggleJustPressed = true; break;
		case Action::CameraView: frame.camZoomJustPressed = true; break;
		default: break;
	}
}

void applyHeld(Action action, float analog, touch_hud::TouchHudCore::FrameOutput& frame)
{
	switch (action) {
		case Action::Sprint: frame.sprintHeld = true; setKey(frame, touch_hud::SampKey::Sprint, ePadKeys::KEY_SPRINT); break;
		case Action::Jump: frame.jumpHeld = true; setKey(frame, touch_hud::SampKey::Jump, ePadKeys::KEY_JUMP); break;
		case Action::Action:
		case Action::VehicleAction: setKey(frame, touch_hud::SampKey::Action, ePadKeys::KEY_ACTION); break;
		case Action::Aim: frame.aimHeld = true; g_aimHeld = true; setKey(frame, touch_hud::SampKey::Handbrake, ePadKeys::KEY_HANDBRAKE); break;
		case Action::Fire:
		case Action::VehicleFire: frame.fireHeld = true; setKey(frame, touch_hud::SampKey::Fire, ePadKeys::KEY_FIRE); break;
		case Action::LookBehind: frame.lookBehindHeld = true; break;
		case Action::Accelerate: {
			const uint8_t value = static_cast<uint8_t>(std::lround(analog * 255.0f));
			if (value > frame.vehAccel) frame.vehAccel = value;
			setKey(frame, touch_hud::SampKey::Sprint, ePadKeys::KEY_SPRINT);
			break;
		}
		case Action::Brake: {
			const uint8_t value = static_cast<uint8_t>(std::lround(analog * 255.0f));
			if (value > frame.vehBrake) frame.vehBrake = value;
			setKey(frame, touch_hud::SampKey::Jump, ePadKeys::KEY_JUMP);
			break;
		}
		case Action::Handbrake: frame.handbrakeHeld = true; setKey(frame, touch_hud::SampKey::Handbrake, ePadKeys::KEY_HANDBRAKE); break;
		case Action::Horn: frame.hornHeld = true; setKey(frame, touch_hud::SampKey::Crouch, ePadKeys::KEY_CROUCH); break;
		case Action::RudderLeft: frame.lookLeftHeld = true; setKey(frame, touch_hud::SampKey::LookLeft, ePadKeys::KEY_LOOK_LEFT); break;
		case Action::RudderRight: frame.lookRightHeld = true; setKey(frame, touch_hud::SampKey::LookRight, ePadKeys::KEY_LOOK_RIGHT); break;
		case Action::Walk: frame.slowWalkHeld = true; setKey(frame, touch_hud::SampKey::Walk, ePadKeys::KEY_WALK); break;
		default: break;
	}
}

} // namespace

void onButton(int button, bool isDown)
{
	if (button < 0 || button >= kButtons) return;
	std::lock_guard<std::mutex> lock(g_inputMutex);
	if (g_input.held[button] == isDown) return;
	g_input.held[button] = isDown;
	(isDown ? g_input.pressedSinceFrame : g_input.releasedSinceFrame)[button] = true;
	g_input.lastUseMs = nowMs();
}

void onAxes(float leftX, float leftY, float rightX, float rightY, float l2, float r2)
{
	std::lock_guard<std::mutex> lock(g_inputMutex);
	g_input.leftX = leftX;
	g_input.leftY = leftY;
	g_input.rightX = rightX;
	g_input.rightY = rightY;
	g_input.l2 = l2;
	g_input.r2 = r2;
	if (std::fabs(leftX) > kStickDeadzone || std::fabs(leftY) > kStickDeadzone
		|| std::fabs(rightX) > kStickDeadzone || std::fabs(rightY) > kStickDeadzone
		|| l2 > kTriggerDeadzone || r2 > kTriggerDeadzone) {
		g_input.lastUseMs = nowMs();
	}
}

void onScreenTouched()
{
	std::lock_guard<std::mutex> lock(g_inputMutex);
	g_input.lastTouchMs = nowMs();
}

bool isActive()
{
	std::lock_guard<std::mutex> lock(g_inputMutex);
	return g_input.lastUseMs != 0 && g_input.lastUseMs >= g_input.lastTouchMs;
}

bool aimIsHeld()
{
	return g_aimHeld;
}

State currentState()
{
	return g_state;
}

std::string currentServer()
{
	const char* ip = Settings::ip();
	return (ip && ip[0]) ? std::string(ip) + ":" + std::to_string(Settings::port()) : std::string();
}

Action actionFor(State state, Button button)
{
	std::lock_guard<std::mutex> lock(g_configMutex);
	return g_layout[static_cast<int>(state)][static_cast<int>(button)];
}

void swapButtons(State state, Button first, Button second)
{
	std::lock_guard<std::mutex> lock(g_configMutex);
	auto& row = g_layout[static_cast<int>(state)];
	std::swap(row[static_cast<int>(first)], row[static_cast<int>(second)]);
}

void resetLayout()
{
	std::lock_guard<std::mutex> lock(g_configMutex);
	g_layout = defaultLayout();
}

std::vector<Bind> getBinds()
{
	std::lock_guard<std::mutex> lock(g_configMutex);
	return g_binds;
}

void setBinds(const std::vector<Bind>& binds)
{
	std::lock_guard<std::mutex> lock(g_configMutex);
	g_binds = binds;
}

const char* actionKey(Action action) { return kActionKeys[static_cast<int>(action)]; }
const char* buttonKey(Button button) { return kButtonKeys[static_cast<int>(button)]; }
const char* stateKey(State state) { return kStateKeys[static_cast<int>(state)]; }

// gamepad.json: { "layout": { "<state>": { "<button>": "<action>" } },
//   "binds": [ { "button", "states": [ "<state>", .. ] | "all", "server", "type": "command" | "key", "command" | "key" } ] }
void saveConfig()
{
	rapidjson::StringBuffer buffer;
	rapidjson::PrettyWriter<rapidjson::StringBuffer> writer(buffer);
	{
		std::lock_guard<std::mutex> lock(g_configMutex);
		writer.StartObject();
		writer.Key("layout");
		writer.StartObject();
		for (int state = 0; state < kStates; ++state) {
			writer.Key(kStateKeys[state]);
			writer.StartObject();
			for (int button = 0; button < kButtons; ++button) {
				writer.Key(kButtonKeys[button]);
				writer.String(kActionKeys[static_cast<int>(g_layout[state][button])]);
			}
			writer.EndObject();
		}
		writer.EndObject();
		writer.Key("binds");
		writer.StartArray();
		for (const Bind& bind : g_binds) {
			writer.StartObject();
			writer.Key("button");
			writer.String(bind.button == Button::Count ? "none" : kButtonKeys[static_cast<int>(bind.button)]);
			writer.Key("states");
			if (bind.states == kAllStates) {
				writer.String("all");
			}
			else {
				writer.StartArray();
				for (int state = 0; state < kStates; ++state) {
					if (bind.states & (1u << state)) writer.String(kStateKeys[state]);
				}
				writer.EndArray();
			}
			writer.Key("server");
			writer.String(bind.server.c_str());
			writer.Key("type");
			writer.String(bind.isKey ? "key" : bind.isPanel ? "panel" : "command");
			if (bind.isKey) {
				writer.Key("key");
				writer.Int(bind.keyCode);
			}
			else if (!bind.isPanel) {
				writer.Key("command");
				writer.String(bind.command.c_str());
			}
			writer.EndObject();
		}
		writer.EndArray();
		writer.EndObject();
	}
	const std::string path = layoutPath();
	FILE* file = path.empty() ? nullptr : std::fopen(path.c_str(), "wb");
	if (!file) {
		spdlog::error("gamepad.json: cannot write {}", path);
		return;
	}
	std::fwrite(buffer.GetString(), 1, buffer.GetSize(), file);
	std::fclose(file);
}

void loadLayout()
{
	std::lock_guard<std::mutex> lock(g_configMutex);
	g_layout = defaultLayout();
	g_binds.clear();
	const std::string path = layoutPath();
	FILE* file = path.empty() ? nullptr : std::fopen(path.c_str(), "rb");
	if (!file) return;
	std::string text;
	char buffer[4096];
	size_t read = 0;
	while ((read = std::fread(buffer, 1, sizeof(buffer), file)) > 0) text.append(buffer, read);
	std::fclose(file);

	rapidjson::Document document;
	if (document.Parse(text.c_str()).HasParseError() || !document.IsObject()) {
		spdlog::warn("gamepad.json: unreadable, using the default layout");
		return;
	}
	if (document.HasMember("binds") && document["binds"].IsArray()) {
		for (const auto& entry : document["binds"].GetArray()) {
			if (!entry.IsObject() || !entry.HasMember("button") || !entry["button"].IsString()) continue;
			// "none" = a command entered in a list, its button is not assigned yet
			const bool unassigned = std::strcmp(entry["button"].GetString(), "none") == 0;
			const int button = unassigned ? kButtons : indexOf(kButtonKeys, kButtons, entry["button"].GetString());
			if (button < 0) continue;
			Bind bind;
			bind.button = static_cast<Button>(button);
			if (entry.HasMember("states") && entry["states"].IsArray()) {
				bind.states = 0;
				for (const auto& stateName : entry["states"].GetArray()) {
					const int state = stateName.IsString() ? indexOf(kStateKeys, kStates, stateName.GetString()) : -1;
					if (state >= 0) bind.states |= static_cast<uint8_t>(1u << state);
				}
			}
			if (entry.HasMember("server") && entry["server"].IsString()) bind.server = entry["server"].GetString();
			bind.isKey = entry.HasMember("type") && entry["type"].IsString() && std::strcmp(entry["type"].GetString(), "key") == 0;
			if (bind.isKey && entry.HasMember("key") && entry["key"].IsInt()) bind.keyCode = entry["key"].GetInt();
			bind.isPanel = entry.HasMember("type") && entry["type"].IsString() && std::strcmp(entry["type"].GetString(), "panel") == 0;
			if (!bind.isKey && !bind.isPanel && entry.HasMember("command") && entry["command"].IsString()) bind.command = entry["command"].GetString();
			if (bind.states != 0) g_binds.push_back(bind);
		}
	}
	if (document.HasMember("layout") && document["layout"].IsObject()) {
		for (const auto& stateEntry : document["layout"].GetObject()) {
			const int state = indexOf(kStateKeys, kStates, stateEntry.name.GetString());
			if (state < 0 || !stateEntry.value.IsObject()) continue;
			for (const auto& buttonEntry : stateEntry.value.GetObject()) {
				const int button = indexOf(kButtonKeys, kButtons, buttonEntry.name.GetString());
				const int action = buttonEntry.value.IsString() ? indexOf(kActionKeys, kActions, buttonEntry.value.GetString()) : -1;
				if (button >= 0 && action >= 0) g_layout[state][button] = static_cast<Action>(action);
			}
		}
	}
	spdlog::info("gamepad.json: {} binds loaded", g_binds.size());
}

void apply(touch_hud::TouchHudCore::FrameOutput& frame, const touch_hud::ContextCapabilities& caps, float screenH)
{
	Input input;
	{
		std::lock_guard<std::mutex> lock(g_inputMutex);
		input = g_input;
		g_input.pressedSinceFrame.fill(false);
		g_input.releasedSinceFrame.fill(false);
	}
	const uint64_t now = nowMs();
	const float dt = g_lastFrameMs ? std::min(0.1f, static_cast<float>(now - g_lastFrameMs) / 1000.0f) : 0.0f;
	g_lastFrameMs = now;
	g_aimHeld = false;
	if (input.lastUseMs == 0) return;

	const State previousState = g_state;
	g_state = detectState();
	if (g_state != previousState) {
		// Release whatever the old state's held buttons were doing; they re-arm on the next press.
		for (int i = 0; i < kButtons; ++i) {
			if (input.held[i] && virtualKeyFor(g_heldAction[i])) TouchHud::applyVirtualKey(virtualKeyFor(g_heldAction[i]), false);
			g_heldAction[i] = Action::None;
		}
		g_trianglePassengerSent = true;
	}

	const int options = static_cast<int>(Button::Options);
	if (input.pressedSinceFrame[options]) {
		g_optionsPressMs = now;
		g_optionsHoldFired = false;
	}
	if (input.held[options] && !g_optionsHoldFired && now - g_optionsPressMs >= kOptionsHoldMs) {
		g_optionsHoldFired = true;
		if (g_java) g_java->showGamepadEditor(static_cast<int>(g_state), currentServer());
	}

	if (caps.context == touch_hud::HudContext::Hidden) {
		// Pause menu and other full-screen states: a short Options still works as ESC (closes the pause menu).
		if (input.releasedSinceFrame[options] && !input.held[options] && !g_optionsHoldFired && g_java) g_java->gamepadEscape();
		return;
	}

	std::lock_guard<std::mutex> configLock(g_configMutex);
	g_psHeldNow = input.held[static_cast<int>(Button::PS)];
	for (int i = 0; i < kButtons; ++i) {
		const Button button = static_cast<Button>(i);
		const bool pressed = input.pressedSinceFrame[i];
		const bool released = input.releasedSinceFrame[i];
		if (pressed && released && input.held[i]) {
			onButtonEdge(button, false, g_state, frame, now); // released and pressed again within one frame
			onButtonEdge(button, true, g_state, frame, now);
			continue;
		}
		if (pressed) onButtonEdge(button, true, g_state, frame, now);
		if (released) onButtonEdge(button, false, g_state, frame, now);
	}

	const int triangle = static_cast<int>(Button::Triangle);
	if (input.held[triangle] && g_heldAction[triangle] == Action::EnterVehicle && g_state == State::OnFoot
		&& !g_trianglePassengerSent && now - g_trianglePressMs >= kPassengerHoldMs) {
		g_trianglePassengerSent = true;
		frame.passengerGJustPressed = true;
	}

	for (int i = 0; i < kButtons; ++i) {
		if (!input.held[i]) continue;
		float analog = 1.0f;
		if (i == static_cast<int>(Button::L2) && input.l2 > kTriggerDeadzone) analog = input.l2;
		if (i == static_cast<int>(Button::R2) && input.r2 > kTriggerDeadzone) analog = input.r2;
		applyHeld(g_heldAction[i], analog, frame);
	}
	// Triggers can be pulled lightly without crossing the digital button threshold.
	const auto& row = g_layout[static_cast<int>(g_state)];
	if (!input.held[static_cast<int>(Button::L2)] && input.l2 > kTriggerDeadzone) {
		const Action action = row[static_cast<int>(Button::L2)];
		if (action == Action::Accelerate || action == Action::Brake) applyHeld(action, input.l2, frame);
	}
	if (!input.held[static_cast<int>(Button::R2)] && input.r2 > kTriggerDeadzone) {
		const Action action = row[static_cast<int>(Button::R2)];
		if (action == Action::Accelerate || action == Action::Brake) applyHeld(action, input.r2, frame);
	}

	// Left stick: analog walk (light tilt = walk, like GTA V) / steering & pitch.
	const float leftX = deadzone(input.leftX, kStickDeadzone);
	const float leftY = deadzone(input.leftY, kStickDeadzone);
	if (leftX != 0.0f || leftY != 0.0f) {
		const int16_t lr = toPadAxis(leftX);
		const int16_t ud = toPadAxis(leftY);
		if (frame.moveLR == 0 && frame.moveUD == 0) {
			frame.moveLR = lr;
			frame.moveUD = ud;
			frame.stickTouched = true;
		}
		if (frame.vehSteerLR == 0 && frame.vehSteerUD == 0) {
			frame.vehSteerLR = lr;
			frame.vehSteerUD = ud;
		}
		if (frame.syncLR == 0 && frame.syncUD == 0) {
			touch_hud::quantizeJoystickToPcSamp(lr, ud, frame.syncLR, frame.syncUD);
		}
	}

	// Right stick: camera, as pixel deltas into the same path the mouse uses.
	const float rightX = deadzone(input.rightX, kStickDeadzone);
	const float rightY = deadzone(input.rightY, kStickDeadzone);
	if ((rightX != 0.0f || rightY != 0.0f) && dt > 0.0f) {
		const float scale = kLookPixelsPerSecond * dt * (screenH / 1080.0f);
		// Square the magnitude for fine aiming near the centre, full speed at the edge.
		TouchHud::injectExternalLookDelta(rightX * std::fabs(rightX) * scale, rightY * std::fabs(rightY) * scale);
	}
}

} // namespace GamepadInput
