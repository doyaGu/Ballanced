#include "NemoAndroid.h"
#include "ProjectSettings.h"
#include "CKAll.h"
#include "GameConfig.h"
#include "Hotfix.h"
#include "InterfaceManager.h"
#include <atomic>
#include <jni.h>

struct PlayerSettings {
    int language;
    bool playOpening;
    bool unlockFramerate;
};

static std::atomic<PlayerSettings> settings{PlayerSettings{1, true, true}};

extern "C" JNIEXPORT void JNICALL
Java_org_ballanced_app_BallancedActivity_setPlayerSettings(JNIEnv *, jclass, jint language,
                                                          jboolean play, jboolean unlock) {
    settings.store({language, play == JNI_TRUE, unlock == JNI_TRUE});
}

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
    const PlayerSettings options = settings.load();
    CGameConfig config;
    config.langId = options.language;
    // The activity supplies an exact 4:3 surface in classic mode.
    if (auto *render = level->GetRenderContext(0)) {
        config.widescreen = render->GetWidth() * 3 != render->GetHeight() * 4;
        SelectScreenMode(render, config.bpp);
    }

    // Older imports may omit the optional opening composition.
    XString intro("Intro.nmo");
    config.skipOpening = !options.playOpening ||
        level->GetCKContext()->GetPathManager()->ResolveFileName(intro, DATA_PATH_IDX) != CK_OK;
    config.unlockWidescreen = true;
    config.unlockHighResolution = true;
    config.unlockFramerate = options.unlockFramerate;
    if (!EditScript(level, config, path))
        level->GetCKContext()->OutputToConsole((CKSTRING)"Optional script fixes were not applied", FALSE);
    return true;
}

extern "C" __attribute__((visibility("default"))) const NemoProject *NemoGetProjectAPI() {
    static const char *const plugins[] = {
#include "ProjectPlugins.inc"
        nullptr,
    };
    static const NemoProjectHooks hooks = {
        plugins, CreateBallanceSettings, DestroyBallanceSettings, PollBallanceCommands,
        CountBallanceSettings, ReadBallanceSetting, WriteBallanceSetting,
    };
    static const NemoProject api = {sizeof(NemoProject), NEMO_PROJECT_VERSION, Configure, &hooks};
    return &api;
}
