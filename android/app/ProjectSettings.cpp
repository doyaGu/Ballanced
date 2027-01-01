#include "ProjectSettings.h"

#include "CKAll.h"
#include "InterfaceManager.h"
#include "VxConfiguration.h"
#include <SDL3/SDL.h>
#include <limits.h>
#include <math.h>
#include <stdlib.h>

namespace {
struct Settings {
    struct Setting {
        XString section, key;
        CKGUID type;
        bool missing;

        const char *Kind() const {
            if (type == CKPGUID_STRING) return "string";
            if (type == CKPGUID_FLOAT) return "float";
            if (type == CKPGUID_BOOL) return "bool";
            return "int";
        }
    };
    XClassArray<Setting> settings;
    CKContext *context;
    InterfaceManager *manager;
    CGameInfo *game = nullptr;
    XString nextFile;

    const char *File() const { return manager->GetRegistryFile(); }

    static void ObserveSetting(void *user, const char *section, const char *key, CKGUID type, bool found) {
        auto &items = static_cast<Settings *>(user)->settings;
        for (int i = 0; i < items.Size(); ++i) {
            auto &item = items[i];
            if (item.type == type && item.section.Compare(section) == 0 && item.key.Compare(key) == 0) {
                item.missing = !found;
                return;
            }
        }
        if (items.Size() < 128 && *key) items.PushBack(Setting{XString(section), XString(key), type, !found});
    }

};
}

bool CreateBallanceSettings(CKContext *context, CKRenderContext *render,
                            const char *file, const char *saves, void **output)
{
    auto *manager = InterfaceManager::GetManager(context);
    if (!manager) return false;
    XString registry;
    if (*saves && !VxMakePath(registry, saves, "settings.ini")) return false;

    auto *state = new Settings;
    state->context = context;
    state->manager = manager;
    if (!registry.Empty()) manager->SetRegistryFile(registry.CStr());
    if (manager->GetRegistryFile()) manager->SetRegistryObserver(Settings::ObserveSetting, state);
    if (!manager->GetGameInfo()) {
        state->game = new CGameInfo(manager->GetDefaultRegistryPath());
        SDL_strlcpy(state->game->path, ".", sizeof(state->game->path));
        const char *base = SDL_strrchr(file, '/');
        SDL_strlcpy(state->game->fileName, base ? base + 1 : file, sizeof(state->game->fileName));
        manager->SetGameInfo(state->game);
    }
    if (render) manager->SetDriver(render->GetDriverIndex());
    manager->SetWindowActivated();
    manager->SetPlayerCommandHandler([](InterfaceManager *tt, const TTPlayerCommand &command, void *) {
        // Android owns the display mode. Keep the validated mode for script queries.
        if (command.type != TT_PLAYER_COMMAND_SCREEN_MODE_CHANGE || command.param1 != tt->GetDriver())
            return 0;
        tt->SetScreenMode(command.param0);
        return 1;
    }, nullptr);
    *output = state;
    return true;
}

void DestroyBallanceSettings(void *user)
{
    auto *state = static_cast<Settings *>(user);
    state->manager->SetRegistryObserver(nullptr, nullptr);
    state->manager->SetPlayerCommandHandler(nullptr, nullptr);
    if (state->game) {
        if (state->manager->GetGameInfo() == state->game) state->manager->SetGameInfo(nullptr);
        delete state->game;
    }
    delete state;
}

NemoProjectAction PollBallanceCommands(void *user, const char **file)
{
    auto &state = *static_cast<Settings *>(user);
    TTPlayerCommand command;
    while (state.manager->PollPlayerCommand(command)) {
        switch (command.type) {
        case TT_PLAYER_COMMAND_EXIT_TO_SYSTEM:
        case TT_PLAYER_COMMAND_EXIT_TO_TITLE:
            return NEMO_PROJECT_EXIT;
        case TT_PLAYER_COMMAND_CMO_RESTART:
            return NEMO_PROJECT_RESTART;
        case TT_PLAYER_COMMAND_CMO_LOAD:
            state.nextFile = command.text;
            *file = state.nextFile.CStr();
            return NEMO_PROJECT_LOAD;
        default:
            state.context->OutputToConsoleEx((CKSTRING)"Unsupported player command %d", command.type);
            break;
        }
    }
    return NEMO_PROJECT_CONTINUE;
}

int CountBallanceSettings(void *user)
{
    const auto &state = *static_cast<Settings *>(user);
    return state.File() ? state.settings.Size() : 0;
}

bool ReadBallanceSetting(void *user, int index, NemoProjectSetting *output)
{
    const auto &state = *static_cast<Settings *>(user);
    const char *path = state.File();
    if (!path || index < 0 || index >= state.settings.Size()) return false;
    const auto &item = state.settings[index];
    VxConfig config(VXCONFIG_ROOT_LOCAL_MACHINE, "", path);
    config.OpenSection(item.section.CStr(), VxConfig::READ);
    *output = {item.section.CStr(), item.key.CStr(), item.Kind(), false, {}};
    output->hasValue = !item.missing &&
        config.ReadStringEntry(item.key.CStr(), output->value, sizeof(output->value));
    return true;
}

bool WriteBallanceSetting(void *user, int index, const char *value)
{
    auto &state = *static_cast<Settings *>(user);
    const char *path = state.File();
    if (!path || index < 0 || index >= state.settings.Size()) return false;
    auto &item = state.settings[index];
    VxConfig config(VXCONFIG_ROOT_LOCAL_MACHINE, "", path);
    if (!value || SDL_strlen(value) > 255) return false;
    const char *key = item.key.CStr();
    const char *section = item.section.CStr();
    char *end = nullptr;
    bool saved = false;
    if (item.type == CKPGUID_STRING) {
        config.OpenSection(section, VxConfig::WRITE);
        config.WriteStringEntry(key, value);
        config.OpenSection(section, VxConfig::READ);
        char read[256]{};
        saved = config.ReadStringEntry(key, read, sizeof(read)) && !SDL_strcmp(value, read);
    } else if (item.type == CKPGUID_FLOAT) {
        float number = strtof(value, &end), read;
        if (end == value || *end || !isfinite(number)) return false;
        config.OpenSection(section, VxConfig::WRITE);
        config.WriteFloatEntry(key, number);
        config.OpenSection(section, VxConfig::READ);
        saved = config.ReadFloatEntry(key, &read) && read == number;
    } else {
        long number = strtol(value, &end, 10);
        if (end == value || *end || number < INT_MIN || number > INT_MAX ||
            (item.type == CKPGUID_BOOL && number != 0 && number != 1)) return false;
        config.OpenSection(section, VxConfig::WRITE);
        config.WriteIntegerEntry(key, int(number));
        config.OpenSection(section, VxConfig::READ);
        int read;
        saved = config.ReadIntegerEntry(key, &read) && read == number;
    }
    if (saved) item.missing = false;
    return saved;
}
