#include "NemoAndroid.h"
#include "CKAll.h"
#include "GameConfig.h"

bool EditScript(CKLevel *level, const CGameConfig &config, const char *resolvedFile);

static bool Configure(CKLevel *level, const char *path) {
    // Expand the horizontal view while keeping the composition's original UI proportions.
    if (auto *render = level->GetRenderContext(0))
        render->ChangeCurrentRenderOptions(CK_RENDER_ADJUSTFOV | CK_RENDER_FIT2DTOCAMERA, CK_RENDER_USECAMERARATIO);

    CGameConfig config;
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
