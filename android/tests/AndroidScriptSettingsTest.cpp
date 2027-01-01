#include "ProjectSettings.h"
#include "CKAll.h"
#include "InterfaceManager.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static void Check(bool ok, const char *message)
{
    if (!ok) {
        fprintf(stderr, "%s\n", message);
        exit(1);
    }
}

static void CheckValue(void *state, int index, const char *type, const char *value)
{
    NemoProjectSetting setting{};
    Check(ReadBallanceSetting(state, index, &setting), "Read setting");
    Check(strcmp(setting.section, "SettingsTest") == 0, "Setting section");
    Check(strcmp(setting.type, type) == 0, "Setting type");
    Check(setting.hasValue == (value != nullptr), "Setting value presence");
    if (value) Check(strcmp(setting.value, value) == 0, "Setting value");
}

int main(int argc, char **argv)
{
    Check(argc == 3, "Expected two writable save directories");
    Check(CKStartUp() == CK_OK, "Start CK");
    auto *plugins = CKGetPluginManager();
    Check(plugins->RegisterPlugin((CKSTRING)"libCK2_3D.so") == CK_OK, "Load render engine");
    Check(plugins->RegisterPlugin((CKSTRING)"libTT_InterfaceManager_RT.so") == CK_OK, "Load interface manager");
    CKContext *ctx = nullptr;
    Check(CKCreateContext(&ctx, nullptr, 0, 0) == CK_OK && ctx, "Create context");
    auto *manager = InterfaceManager::GetManager(ctx);
    Check(manager != nullptr, "Interface manager");

    void *state = nullptr;
    Check(CreateBallanceSettings(ctx, nullptr, "scene.cmo", argv[1], &state), "Attach settings");
    Check(CountBallanceSettings(state) == 0, "Unobserved settings");
    manager->NotifyRegistryRead("SettingsTest", "name", CKPGUID_STRING, false);
    manager->NotifyRegistryRead("SettingsTest", "count", CKPGUID_INT, false);
    manager->NotifyRegistryRead("SettingsTest", "scale", CKPGUID_FLOAT, false);
    manager->NotifyRegistryRead("SettingsTest", "enabled", CKPGUID_BOOL, false);
    manager->NotifyRegistryRead("SettingsTest", "name", CKPGUID_STRING, false);
    Check(CountBallanceSettings(state) == 4, "Deduplicate observed settings");
    CheckValue(state, 0, "string", nullptr);
    Check(!WriteBallanceSetting(state, 1, "17extra"), "Reject invalid integer");
    Check(!WriteBallanceSetting(state, 2, "nan"), "Reject nonfinite float");
    Check(!WriteBallanceSetting(state, 3, "2"), "Reject invalid boolean");
    Check(WriteBallanceSetting(state, 0, "Rock & Roll"), "Write string");
    Check(WriteBallanceSetting(state, 1, "-17"), "Write integer");
    Check(WriteBallanceSetting(state, 2, "1.25"), "Write float");
    Check(WriteBallanceSetting(state, 3, "1"), "Write boolean");
    CheckValue(state, 0, "string", "Rock & Roll");
    CheckValue(state, 1, "int", "-17");
    CheckValue(state, 3, "bool", "1");
    DestroyBallanceSettings(state);

    Check(CreateBallanceSettings(ctx, nullptr, "scene.cmo", argv[2], &state), "Attach second project");
    manager->NotifyRegistryRead("SettingsTest", "count", CKPGUID_INT, false);
    CheckValue(state, 0, "int", nullptr);
    Check(WriteBallanceSetting(state, 0, "81"), "Write second project");
    DestroyBallanceSettings(state);
    CKCloseContext(ctx);
    ctx = nullptr;
    Check(CKCreateContext(&ctx, nullptr, 0, 0) == CK_OK && ctx, "Reopen context");
    manager = InterfaceManager::GetManager(ctx);
    Check(CreateBallanceSettings(ctx, nullptr, "scene.cmo", argv[1], &state), "Reopen first project");
    manager->NotifyRegistryRead("SettingsTest", "count", CKPGUID_INT, true);
    manager->NotifyRegistryRead("SettingsTest", "scale", CKPGUID_FLOAT, true);
    CheckValue(state, 0, "int", "-17");
    NemoProjectSetting scale{};
    Check(ReadBallanceSetting(state, 1, &scale) && scale.hasValue &&
          strtof(scale.value, nullptr) == 1.25f, "Persistent float");
    DestroyBallanceSettings(state);
    CKCloseContext(ctx);
    CKShutdown();
    puts("Android script settings passed");
    return 0;
}
