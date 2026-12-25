#include "OobCollision.h"
#include "Game.h"
#include "Object.h"
#include "Util.h"
#include "Vehicle.h"
#include "Engine/Symbols.h"
#include "../Net/NetGame.h"
#include "../Net/VehiclePool.h"
#include "../Client.h"
#include "Core/PtrNode.h"
#include <SA.h>
#include <spdlog/spdlog.h>
#include <unordered_map>
#include <unordered_set>
#include <chrono>

/**
 * Out-of-bounds (|x/y| > 3000) collision support is now ONLY about CColStore
 * streaming — repeat-sector registration needs no out-of-bounds handling at
 * all: the hooked CPhysical::Add no longer rejects out-of-range coords, and
 * every engine scanner (CheckCollision / ProcessShift / ProcessVerticalLine /
 * ProcessLineOfSight) hashes raw coords into the same mod-16 repeat-sector
 * buckets, while CPhysical::RemoveAndAdd never had a range rejection in the
 * first place. In-bounds and out-of-bounds entities share the engine's own
 * single path. (The old manual injection chain — InjectIntoRepeatSectors /
 * UnlinkFromRepeatSectors / per-entity injected-record bookkeeping — was
 * deleted together with the GetBoundRect dead-zone remapping it propped up.)
 *
 * CColStore streaming is position-driven: the quadtree only ever matches
 * in-bounds positions, so a shared colModel on an OOB entity stays an empty
 * shell — meaning ZERO collision, not a bound-sphere fallback
 * (ProcessColModels early-outs on null m_pColData). The def array is 255
 * entries and always present, so AddRef / RemoveRef are safe on any valid
 * slot id.
 * The engine's own force-load recipe (LoadAllCollision /
 * LoadAllBoundingBoxes) is RequestModel + LoadAllRequestedModels — the async
 * channel starves col requests queued outside position matching, so we pump
 * it synchronously once after the object/vehicle scan, batching distinct slots.
 */
// slot -> whether the existing archive must be rebound by a one-shot reload.
static std::unordered_map<int, bool> s_oobColPending;
static std::unordered_set<int> s_oobColReloaded;
static std::unordered_set<int> s_oobColSettled;

static bool OobColDefLoaded(int iSlot)
{
	auto ppStore = eng::as<uintptr_t*>(eng::Sym::CColStore_ms_pColPool);
	uintptr_t uStore = ppStore ? *ppStore : 0;
	char* pDefs = uStore ? *reinterpret_cast<char**>(uStore) : nullptr;
	return pDefs && pDefs[iSlot * 44 + 40];
}

bool IsOobColSlotSettled(int iSlot)
{
	if (iSlot <= 0 || iSlot >= 255) {
		return true;
	}
	return s_oobColSettled.count(iSlot) != 0;
}

bool PinOobColSlot(sa::CColModel* pCM, int& iPinnedSlot)
{
	int iSlot = (pCM && !pCM->m_bIsSingleColDataAlloc)
			? (int) pCM->m_nColSlot : -1;
	if (iSlot <= 0 || iSlot >= 255) iSlot = -1;
	if (iPinnedSlot == iSlot) return false;
	if (iPinnedSlot >= 0) {
		eng::fn::CColStore_RemoveRef( iPinnedSlot);
	}
	iPinnedSlot = -1;
	if (iSlot >= 0) {
		eng::fn::CColStore_AddRef( iSlot);
		iPinnedSlot = iSlot;
	}
	return true;
}

void RequestOobColSlot(sa::CColModel* pCM, int iPinnedSlot,
		uint32_t& dwLastReqTick)
{
	if (!pCM || pCM->m_pColData || iPinnedSlot <= 0 || iPinnedSlot >= 255) return;
	if (s_oobColPending.count(iPinnedSlot)) return;
	if (s_oobColSettled.count(iPinnedSlot)) {
		// This CColStore archive slot has already been force-loaded and bound via LoadCol,
		// yet pCM->m_pColData remained null (e.g. non-collidable decal/foliage base models
		// like 16014 / 16403). Never re-request or trigger synchronous LoadAllRequestedModels
		// stalls for models that genuinely carry no collision geometry in their .col archive.
		return;
	}

	uint32_t dwNow = GetTickCount();
	if (dwNow - dwLastReqTick <= 500) return;
	dwLastReqTick = dwNow;

	if (!eng::fn::CStreaming_IsObjectInCdImage(25000 + iPinnedSlot)) {
		s_oobColSettled.insert(iPinnedSlot);
		return;
	}

	// If the col archive is already marked loaded AND we already ran our one-shot reload,
	// LoadCol binding has definitely completed for this slot — mark settled and stop polling.
	if (OobColDefLoaded(iPinnedSlot) && s_oobColReloaded.count(iPinnedSlot)) {
		s_oobColSettled.insert(iPinnedSlot);
		return;
	}

	// A "loaded" col file whose colData never showed up may have been parsed at a moment
	// when binding skipped this model — binding only runs inside LoadCol, so force at most
	// one reload cycle per slot.
	const bool needsReload = OobColDefLoaded(iPinnedSlot)
		&& s_oobColReloaded.count(iPinnedSlot) == 0;
	// Do not evict an already-loaded collision archive before the batch pump.
	// This keeps existing collision live throughout the object/vehicle scan.
	if (!needsReload) eng::fn::CStreaming_RequestModel(25000 + iPinnedSlot, 0x18);
	s_oobColPending.emplace(iPinnedSlot, needsReload);
}

void PumpOobColRequests()
{
	if (s_oobColPending.empty()) return;
	// No extra frame or cooldown before the first collision load: warp floors
	// need collision now. Only the existing per-entity retry delay remains.
	const auto start = std::chrono::steady_clock::now();
	bool needPump = false;
	for (const auto& entry : s_oobColPending) {
		const int slot = entry.first;
		if (entry.second && OobColDefLoaded(slot)) {
			eng::fn::CStreaming_RemoveModel(25000 + slot);
			s_oobColReloaded.insert(slot);
			spdlog::info("OOBCol: force reload slot={}", slot);
		}
		if (!OobColDefLoaded(slot)) {
			eng::fn::CStreaming_RequestModel(25000 + slot, 0x18);
			needPump = true;
		}
	}
	// The priority load services the entire batch, not one call per slot.
	if (needPump) eng::fn::CStreaming_LoadAllRequestedModels(true);
	for (const auto& entry : s_oobColPending) {
		const int slot = entry.first;
		if (OobColDefLoaded(slot)) {
			s_oobColReloaded.insert(slot);
			s_oobColSettled.insert(slot);
		}
	}
	const auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
		std::chrono::steady_clock::now() - start).count();
	if (ms >= 8) spdlog::info("Map streaming: OOB collision batch {} slots, {} ms", s_oobColPending.size(), ms);
	s_oobColPending.clear();
}

/** one-shot state dump when a pin lands on a slot — reads the CColDef
 *  (refcount @+38 / loaded flag @+40) via ms_pColPool's def array, and
 *  whether streaming has a file registered for 25000+slot at all. */
void LogOobColPin(int iModel, int iSlot)
{
	if (iSlot < 0) return;
	int iRef = -1, iLoaded = -1, iMin = -1, iMax = -1;
	auto ppStore = eng::as<uintptr_t*>(eng::Sym::CColStore_ms_pColPool);
	uintptr_t uStore = ppStore ? *ppStore : 0;
	char* pDefs = uStore ? *reinterpret_cast<char**>(uStore) : nullptr;
	if (pDefs) {
		char* pDef = pDefs + iSlot * 44;
		iMin = (int) *reinterpret_cast<int16_t*>(pDef + 34);
		iMax = (int) *reinterpret_cast<int16_t*>(pDef + 36);
		iRef = (int) *reinterpret_cast<int16_t*>(pDef + 38);
		iLoaded = (int) *reinterpret_cast<uint8_t*>(pDef + 40);
	}
	bool bInImg = eng::fn::CStreaming_IsObjectInCdImage( 25000 + iSlot);
	static std::unordered_set<int> s_loggedPinSlots;
	if (s_loggedPinSlots.insert(iSlot).second) {
		spdlog::info("OOBCol: model={} pin slot={} ref={} loaded={} "
				"range=[{},{}] inImg={}",
				iModel, iSlot, iRef, iLoaded, iMin, iMax, (int) bInImg);
	} else {
		spdlog::debug("OOBCol: model={} pin slot={} ref={} loaded={} "
				"range=[{},{}] inImg={}",
				iModel, iSlot, iRef, iLoaded, iMin, iMax, (int) bInImg);
	}
}

/**
 * Vehicles share the same position-streamed colModel problem as objects:
 * an unpinned slotted colModel stays an empty shell out of bounds, so the
 * vehicle's own mesh collision (against object floors and the map) is zero
 * and it wades straight through geometry. Pin the col slot of every OOB
 * pool vehicle; release the pin when it comes back in bounds or dies.
 * (Their repeat-sector records need no help — the hooked CPhysical::Add
 * accepts any coordinate and ProcessShift/ProcessCollision re-register
 * moving vehicles natively through the hooked RemoveAndAdd.)
 */
struct OobVehicleColPin {
	int pinnedColSlot = -1;
	uint32_t lastColReqTick = 0;
	uint32_t seenSeq = 0;
};
static std::unordered_map<sa::CVehicle*, OobVehicleColPin> s_oobVehColPins;
static uint32_t s_oobVehPinSeq = 0;

void ProcessOobVehicleColPins()
{
	CVehiclePool* pVehiclePool = pNetGame ? pNetGame->GetVehiclePool() : nullptr;
	if (!pVehiclePool) return;

	const int lastVehId = pVehiclePool->m_iLastVehicleID;
	if (lastVehId < 0 && s_oobVehColPins.empty()) {
		return;
	}

	uint32_t seq = ++s_oobVehPinSeq;
	if (seq == 0u) {
		seq = ++s_oobVehPinSeq;
		for (auto& kv : s_oobVehColPins) {
			kv.second.seenSeq = 0u;
		}
	}

	for (int i = 0; i <= lastVehId && i < MAX_VEHICLES; i++) {
		CVehicle* pVeh = pVehiclePool->GetAt((VEHICLEID) i);
		if (!pVeh || !pVeh->m_pVehicle || !pVeh->VerifyInstance()) continue;
		sa::CVehicle* pEnt = pVeh->m_pVehicle;

		const sa::CVector& vp = pEnt->GetPosition();
		bool bOob = vp.x < -3000.0f || vp.x > 3000.0f
				|| vp.y < -3000.0f || vp.y > 3000.0f;
		auto it = s_oobVehColPins.find(pEnt);
		if (!bOob) {
			if (it != s_oobVehColPins.end()) {
				if (it->second.pinnedColSlot >= 0) {
					eng::fn::CColStore_RemoveRef(it->second.pinnedColSlot);
				}
				s_oobVehColPins.erase(it);
			}
			continue;
		}

		auto& pin = s_oobVehColPins[pEnt];
		pin.seenSeq = seq;
		sa::CBaseModelInfo* pMI = GetModelInfoByID(pEnt->m_nModelIndex);
		sa::CColModel* pCM = pMI ? pMI->m_pColModel : nullptr;
		if (PinOobColSlot(pCM, pin.pinnedColSlot)) {
			LogOobColPin(pEnt->m_nModelIndex, pin.pinnedColSlot);
		}
		RequestOobColSlot(pCM, pin.pinnedColSlot, pin.lastColReqTick);
	}

	for (auto it = s_oobVehColPins.begin(); it != s_oobVehColPins.end();) {
		if (it->second.seenSeq == seq) ++it;
		else {
			if (it->second.pinnedColSlot >= 0) {
				eng::fn::CColStore_RemoveRef(it->second.pinnedColSlot);
			}
			it = s_oobVehColPins.erase(it);
		}
	}
}
