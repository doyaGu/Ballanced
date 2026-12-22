#include "NemoAndroid.h"
#include "CKAll.h"
#include "GameConfig.h"
#include "InterfaceManager.h"

bool EditScript(CKLevel *level, const CGameConfig &config, const char *resolvedFile);

static void SelectScreenMode(CKRenderContext *render, int bpp) {
    CKContext *context = render->GetCKContext();
    InterfaceManager *manager = InterfaceManager::GetManager(context);
    VxDriverDesc *driver = context->GetRenderManager()->GetRenderDriverDescription(render->GetDriverIndex());
    if (!manager || !driver) return;

    // Graphics looks up a driver mode ID in the BPP-filtered table, not a row index.
    int best = -1;
    for (int i = 0; i < driver->DisplayModeCount; ++i) {
        const VxDisplayMode &mode = driver->DisplayModes[i];
        if (mode.Bpp != bpp) continue;
        if (best < 0) best = i;
        if (mode.Width == render->GetWidth() && mode.Height == render->GetHeight())
            best = i;
    }
    if (best >= 0) manager->SetScreenMode(best);
}

static bool Configure(CKLevel *level, const char *path) {
    CGameConfig config;
    // Expand the horizontal view while keeping the composition's original UI proportions.
    if (auto *render = level->GetRenderContext(0)) {
        render->ChangeCurrentRenderOptions(CK_RENDER_ADJUSTFOV | CK_RENDER_FIT2DTOCAMERA, CK_RENDER_USECAMERARATIO);
        SelectScreenMode(render, config.bpp);
    }

    config.skipOpening = true;
    config.unlockWidescreen = true;
    config.unlockHighResolution = true;
    config.unlockFramerate = true;
    if (!EditScript(level, config, path))
        level->GetCKContext()->OutputToConsole((CKSTRING)"Optional script fixes were not applied", FALSE);
    return true;
}

extern "C" __attribute__((visibility("default"))) const NemoProject *NemoGetProjectAPI() {
    static const NemoProject api = {sizeof(NemoProject), NEMO_PROJECT_VERSION, Configure};
    return &api;
}
