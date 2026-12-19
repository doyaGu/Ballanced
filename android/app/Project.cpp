#include "NemoAndroid.h"
#include "CKAll.h"
#include "GameConfig.h"

bool EditScript(CKLevel *level, const CGameConfig &config, const char *resolvedFile);

static bool Configure(CKLevel *level, const char *path) {
    CGameConfig config;
    config.skipOpening = true;
    config.unlockWidescreen = true;
    config.unlockHighResolution = true;
    config.unlockFramerate = true;
    return EditScript(level, config, path);
}

extern "C" __attribute__((visibility("default"))) const NemoProject *NemoGetProjectAPI() {
    static const NemoProject api = {sizeof(NemoProject), NEMO_PROJECT_VERSION, Configure};
    return &api;
}
