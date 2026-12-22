// Opt-in asset test. This entry point is never linked into the shipping Player.
#include "CmdlineParser.h"
#include "GamePlayer.h"
#include "InterfaceManager.h"
#include "Logger.h"
#include "PlayerOptions.h"
#include "Utils.h"
#include "performance/FrameTiming.h"
#include <SDL3/SDL.h>
#include <SDL3/SDL_main.h>
#include <cmath>
#include <cstdio>
#include <cstring>

namespace {
template<class Predicate>
bool WaitFor(CGamePlayer &player, const char *step, Uint64 timeout, Predicate ready)
{
    const auto deadline = SDL_GetTicks() + timeout;
    while (SDL_GetTicks() < deadline && player.Update()) {
        if (ready()) return true;
        SDL_Delay(1);
    }
    return SDL_SetError("Player stopped or timed out at %s", step);
}

bool Advance(CGamePlayer &player, Uint64 milliseconds)
{
    const auto until = SDL_GetTicks() + milliseconds;
    return WaitFor(player, "frame advancement", milliseconds + 5000, [&] { return SDL_GetTicks() >= until; });
}

bool Press(CGamePlayer &player, SDL_Window *window, SDL_Scancode key, Uint64 duration)
{
    SDL_Event event{};
    event.key.windowID = SDL_GetWindowID(window);
    event.key.scancode = key;
    event.key.key = SDL_GetKeyFromScancode(key, SDL_KMOD_NONE, false);
    constexpr bool keyStates[] = {true, false};
    for (bool down : keyStates) {
        event.type = down ? SDL_EVENT_KEY_DOWN : SDL_EVENT_KEY_UP;
        event.key.down = down;
        event.key.timestamp = SDL_GetTicksNS();
        if (!SDL_PushEvent(&event) || !Advance(player, down ? duration : 100)) return false;
    }
    return true;
}

// Mouse movement can change the highlighted row between the two Return presses.
// Navigate at most one menu cycle and confirm only the requested button.
bool ConfirmMenuItem(CGamePlayer &player, SDL_Window *window, const char *name, int rows)
{
    auto *button = static_cast<CK2dEntity *>(player.GetCKContext()->GetObjectByNameAndClass(
        name, CKCID_2DENTITY));
    if (!button || !button->IsVisible()) return SDL_SetError("Missing menu button %s", name);
    for (int i = 0; i < rows; ++i) {
        if (i && (!Press(player, window, SDL_SCANCODE_UP, 100) || !Advance(player, 400))) return false;
        auto *material = button->GetMaterial();
        if (material && material->GetName() && std::strcmp(material->GetName(), "M_Button_Over") == 0)
            return Press(player, window, SDL_SCANCODE_RETURN, 150);
    }
    return SDL_SetError("Could not select %s", name);
}

// Twilight Zone uses a rotating 3D menu. Project its pick mesh each
// frame and convert drawable pixels to SDL window coordinates.
bool EnterZone(CGamePlayer &player, SDL_Window *window)
{
    auto *render = player.GetRenderContext();
    int width, height;
    if (!SDL_GetWindowSize(window, &width, &height)) return false;
    float oldX, oldY;
    SDL_GetMouseState(&oldX, &oldY);
    const auto start = SDL_GetTicks();
    bool pressed = false, released = false, moved = false;
    while (SDL_GetTicks() - start < 550 && player.Update() && SDL_GetKeyboardFocus() == window) {
        auto *object = player.GetCKContext()->GetObjectByNameAndParentClass(
            "I_Zone_SuDu_Pick", CKCID_3DENTITY, nullptr);
        if (!object || !render->GetWidth() || !render->GetHeight()) break;
        auto *pick = static_cast<CK3dEntity *>(object);
        VxVector center = pick->GetBoundingBox(TRUE).GetCenter(), pixel;
        render->Transform(&pixel, &center, pick);
        const float x = pixel.x * width / render->GetWidth();
        const float y = pixel.y * height / render->GetHeight();
        if (!(x >= 0 && x < width && y >= 0 && y < height)) break;
        // Picking reads the SDL cursor position. Button events stay in this process.
        SDL_WarpMouseInWindow(window, x, y);
        moved = true;
        const auto elapsed = SDL_GetTicks() - start;
        const bool down = elapsed >= 150 && elapsed < 350;
        if (down != pressed) {
            SDL_Event event{};
            event.type = down ? SDL_EVENT_MOUSE_BUTTON_DOWN : SDL_EVENT_MOUSE_BUTTON_UP;
            event.button.windowID = SDL_GetWindowID(window);
            event.button.timestamp = SDL_GetTicksNS();
            event.button.button = SDL_BUTTON_LEFT;
            event.button.down = down;
            event.button.clicks = 1;
            event.button.x = x;
            event.button.y = y;
            if (!SDL_PushEvent(&event)) break;
            pressed = down;
            released = !down;
        }
        SDL_Delay(4);
    }
    if (moved && SDL_GetKeyboardFocus() == window) SDL_WarpMouseInWindow(window, oldX, oldY);
    return released || SDL_SetError("Could not pick the Twilight Zone entrance");
}

bool CheckProjection(CKRenderContext *render)
{
    auto *camera = render->GetAttachedCamera();
    if (!camera || camera->GetProjectionType() != CK_PERSPECTIVEPROJECTION)
        return SDL_SetError("Expected a perspective camera");
    int width, height;
    camera->GetAspectRatio(width, height);
    const VxMatrix &matrix = render->GetProjectionTransformationMatrix();
    const float vertical = float(width) / height / std::tan(camera->GetFov() * .5f);
    const float horizontal = vertical * render->GetHeight() / render->GetWidth();
    if (std::fabs(matrix[0][0] - horizontal) > .0001f || std::fabs(matrix[1][1] - vertical) > .0001f)
        return SDL_SetError("Unexpected widescreen projection for %s", camera->GetName());
    return true;
}

bool CheckLifeHud(CGamePlayer &player)
{
    auto *ctx = player.GetCKContext();
    auto *energy = static_cast<CKBehavior *>(ctx->GetObjectByNameAndClass("Gameplay_Energy", CKCID_BEHAVIOR));
    auto *end = static_cast<CK2dEntity *>(ctx->GetObjectByNameAndParentClass(
        "Interface_Life_End", CKCID_2DENTITY, nullptr));
    Vx2DVector start;
    if (!energy || !end || end->GetPosition(start, TRUE) != CK_OK)
        return SDL_SetError("Missing life HUD or energy script");

    if (player.GetConfig().widescreen) {
        auto *render = player.GetRenderContext();
        if (!CheckProjection(render)) return false;
        auto *points = static_cast<CK2dEntity *>(ctx->GetObjectByNameAndClass("Interface_Points_bg", CKCID_2DENTITY));
        if (!points) return SDL_SetError("Missing points HUD");
        VxRect score, lives, reference;
        points->GetRect(score);
        points->GetHomogeneousRect(reference);
        end->GetRect(lives);
        const float width = render->Get2dRect().GetWidth();
        if (std::fabs(score.left - reference.left * width) > 1 ||
            std::fabs(lives.left - (render->GetWidth() - (1 - start.x) * width)) > 1)
            return SDL_SetError("HUD does not follow the screen edges");
    }

    auto *messages = ctx->GetMessageManager();
    auto check = [&](const char *message, float expected) {
        messages->SendMessageSingle(messages->AddMessageType(message), energy->GetOwner());
        if (!Advance(player, 1000)) return false;
        Vx2DVector position;
        if (end->GetPosition(position, TRUE) != CK_OK) return SDL_SetError("Missing life HUD position");
        if (std::fabs(position.x - expected) > 0.0001f)
            return SDL_SetError("%s moved life HUD to %.6f, expected %.6f", message, position.x, expected);
        return true;
    };
    // Gameplay_Energy spaces life balls by 0.0387 in sprite coordinates.
    return check("Life_Up", start.x - 0.0387f) && check("Sub Life", start.x);
}

bool CheckOpening(CGamePlayer &player)
{
    auto *render = player.GetRenderContext();
    auto sprite = [&](const char *name) {
        return static_cast<CK2dEntity *>(player.GetCKContext()->GetObjectByNameAndClass(name, CKCID_2DENTITY));
    };
    if (!WaitFor(player, "opening clouds", 30000, [&] {
            auto *cloud = sprite("Wolke_1");
            return cloud && cloud->IsVisible();
        })) return false;

    auto *left = sprite("Rand_links");
    auto *right = sprite("Rand_rechts");
    if (!left || !right) return SDL_SetError("Missing opening masks");
    VxRect a, b;
    left->GetRect(a);
    right->GetRect(b);
    const VxRect layout = render->Get2dRect();
    if (a.right >= b.left || (player.GetConfig().widescreen &&
        (a.left >= layout.left || b.right <= layout.right)))
        return SDL_SetError("Opening masks do not cover the cloud animation");
    return true;
}

bool CheckWidescreen(CGamePlayer &player, SDL_Window *window)
{
    auto *render = player.GetRenderContext();
    constexpr CKDWORD flags = CK_RENDER_ADJUSTFOV | CK_RENDER_FIT2DTOCAMERA;
    if ((render->GetCurrentRenderOptions() & (flags | CK_RENDER_USECAMERARATIO)) != flags)
        return SDL_SetError("Unexpected widescreen render options");
    auto *panel = static_cast<CK2dEntity *>(player.GetCKContext()->GetObjectByNameAndClass(
        "M_BlackScreen", CKCID_2DENTITY));
    auto *start = static_cast<CK2dEntity *>(player.GetCKContext()->GetObjectByNameAndClass(
        "M_Main_But_1", CKCID_2DENTITY));
    if (!panel || !start) return SDL_SetError("Missing menu panel or Start button");
    int width, height;
    if (!SDL_GetWindowSize(window, &width, &height)) return false;
    auto resize = [&](int w, int h) {
        if (!SDL_SetWindowSize(window, w, h) || !SDL_SyncWindow(window)) return false;
        int x, y;
        if (!SDL_GetWindowSizeInPixels(window, &x, &y) ||
            !WaitFor(player, "menu resize", 5000, [&] {
                return render->GetWidth() == x && render->GetHeight() == y;
            }) || !Advance(player, 150)) return false;
        VxRect rect;
        panel->GetRect(rect);
        float expected = 0.4f * XMin(float(x), float(y) * 16 / 9);
        if (std::fabs(rect.GetWidth() - expected) > 1 || std::fabs(rect.GetHCenter() - x * .5f) > 1)
            return SDL_SetError("Menu width %.2f at %dx%d, expected %.2f", rect.GetWidth(), x, y, expected);
        // Compute the screen point independently of the engine's mouse conversion.
        int left, top;
        if (!SDL_GetWindowPosition(window, &left, &top) || !SDL_GetWindowSize(window, &w, &h)) return false;
        start->GetRect(rect);
        Vx2DVector point(left + rect.GetHCenter() * w / x, top + rect.GetVCenter() * h / y);
        render->ScreenToClient(&point);
        if (render->Pick2D(point) != start)
            return SDL_SetError("Start button missed at %.1f, %.1f after resize to %dx%d", point.x, point.y, x, y);
        return CheckProjection(render);
    };
    return resize(960, 540) && resize(800, 600) && resize(960, 540) && resize(width, height);
}

bool CheckGame(CGamePlayer &player)
{
    auto *ctx = player.GetCKContext();
    auto *render = player.GetRenderContext();
    auto camera = [&](const char *name) {
        auto *cam = render->GetAttachedCamera();
        return cam && cam->GetName() && std::strcmp(cam->GetName(), name) == 0;
    };
    auto capture = [&](const char *path) {
        return render->DumpToFile(path, nullptr, VXBUFFER_BACKBUFFER) == CK_OK;
    };
    if (!player.GetConfig().skipOpening && !CheckOpening(player)) return false;
    if (!WaitFor(player, "main menu", 30000, [&] { return camera("Cam_MenuLevel"); }) ||
        !Advance(player, 1000) || !capture("menu.bmp") || !MeasureFrameTiming(player, "menu")) return false;

    SDL_Window *window = SDL_GetKeyboardFocus();
    const char *selection = SDL_getenv("BALLANCE_SMOKE_LEVEL");
    const int requested = selection ? SDL_atoi(selection) : 1;
    const bool zone = requested == 13;
    // Keyboard events can address a single SDL window by ID in background
    // test sessions. The zone picker always needs foreground mouse focus.
    if (!window && !zone && SDL_getenv("BALLANCE_SMOKE_BACKGROUND_KEYS")) {
        int count = 0;
        SDL_Window **windows = SDL_GetWindows(&count);
        if (windows && count == 1) window = windows[0];
        SDL_free(windows);
    }
    if (!window) return SDL_SetError("Player must have keyboard focus for the input test");
    if (player.GetConfig().widescreen) {
        if (!CheckWidescreen(player, window)) return false;
    } else if (render->GetCurrentRenderOptions() & (CK_RENDER_ADJUSTFOV | CK_RENDER_FIT2DTOCAMERA)) {
        return SDL_SetError("Widescreen options active in classic mode");
    }
    if (!ConfirmMenuItem(player, window, "M_Main_But_1", 5) || !Advance(player, 1750)) return false;
    char button[32];
    std::snprintf(button, sizeof(button), "M_Start_But_%02d", requested);
    if (!ConfirmMenuItem(player, window, button, 14)) return false;
    if (zone && (!Advance(player, 4200) || !EnterZone(player, window))) return false;
    if (!WaitFor(player, "game camera", 45000, [&] { return camera("InGameCam"); })) return false;
    if (player.GetConfig().widescreen) {
        auto *bar = static_cast<CK2dEntity *>(ctx->GetObjectByNameAndClass("Ladebalken", CKCID_2DENTITY));
        if (!bar) return SDL_SetError("Missing loading bar");
        VxRect rect;
        bar->GetRect(rect);
        if (std::fabs(rect.left) > 1 || std::fabs(rect.right - render->GetWidth()) > 1 ||
            std::fabs(rect.bottom - render->GetHeight()) > 1 || std::fabs(rect.GetHeight() - .03f * render->GetHeight()) > 1)
            return SDL_SetError("Loading bar does not span the bottom of the window");
    }

    auto *level = static_cast<CKDataArray *>(ctx->GetObjectByNameAndClass("CurrentLevel", CKCID_DATAARRAY));
    int id = 0;
    if (!level || !level->GetElementValue(0, 0, &id) || id != requested)
        return SDL_SetError("Unexpected level %d", id);
    // Exit the authored tutorial via its normal key binding. A missing Text
    // directory leaves the camera running indefinitely with a hidden ball.
    if (id == 1 && (!Advance(player, 2500) || !Press(player, window, SDL_SCANCODE_Q, 150))) return false;
    auto *game = static_cast<CKBehavior *>(ctx->GetObjectByNameAndClass("Gameplay_Ingame", CKCID_BEHAVIOR));
    auto ball = [&]() -> CK3dEntity * {
        if (!game) return nullptr;
        for (int i = 0; i < game->GetLocalParameterCount(); ++i) {
            auto *param = game->GetLocalParameter(i);
            if (param->GetName() && std::strcmp(param->GetName(), "ActiveBall") == 0)
                return static_cast<CK3dEntity *>(param->GetValueObject());
        }
        return nullptr;
    };
    char scene[24], path[32];
    std::snprintf(scene, sizeof(scene), "level%02d", id);
    std::snprintf(path, sizeof(path), "%s.bmp", scene);
    if (!WaitFor(player, "visible player ball", 15000, [&] {
            auto *entity = ball();
            return entity && entity->IsVisible();
        }) || !Advance(player, 2200) || !capture(path) || !MeasureFrameTiming(player, scene)) return false;
    VxStats stats{};
    render->GetStats(&stats);
    std::printf("Level %02d at %dx%d, %.1f smoothed fps, %d triangles\n", id, render->GetWidth(),
                render->GetHeight(), stats.SmoothedFps, stats.NbTrianglesDrawn);

    int width = 0, height = 0;
    if (!SDL_GetWindowSize(window, &width, &height)) return false;
    std::printf("Game window %dx%d\n", width, height);
    const int pixels = render->GetWidth();
    // Exercise the life animations at the 16:10 aspect ratio from issue #6.
    const int wideWidth = width + 80;
    if (!SDL_SetWindowSize(window, wideWidth, wideWidth * 5 / 8) ||
        !WaitFor(player, "grow window", 5000, [&] { return render->GetWidth() > pixels; }) ||
        !Advance(player, 250) || !CheckLifeHud(player) ||
        !SDL_SetWindowSize(window, width, height) ||
        !WaitFor(player, "restore window", 5000, [&] { return render->GetWidth() == pixels; })) return false;

    VxVector start, finish;
    if (!ball()) return false;
    ball()->GetPosition(&start);
    if (!Press(player, window, SDL_SCANCODE_UP, 700) || !ball()) return false;
    ball()->GetPosition(&finish);
    const float distance = std::hypot(finish.x - start.x, finish.z - start.z);
    std::printf("Player ball moved %.2f units\n", distance);
    if (!(distance > 0.5f)) return SDL_SetError("Player ball did not move after input");
    if (!capture("moving.bmp")) return false;
    if (!SDL_getenv("BALLANCE_SMOKE_FULLSCREEN")) return true;

    const int driver = player.GetConfig().driver;
    constexpr bool fullscreenStates[] = {true, false};
    for (bool enter : fullscreenStates) {
        int command = enter ? TT_PLAYER_COMMAND_GO_FULLSCREEN : TT_PLAYER_COMMAND_STOP_FULLSCREEN;
        if (!InterfaceManager::SendPlayerCommand(ctx, command) ||
            !WaitFor(player, enter ? "enter fullscreen" : "leave fullscreen", 10000, [&] {
                return bool(SDL_GetWindowFlags(window) & SDL_WINDOW_FULLSCREEN) == enter &&
                       bool(render->IsFullScreen()) == enter;
            }) || !Advance(player, 500) || player.GetConfig().driver != driver ||
            !capture(enter ? "fullscreen.bmp" : "restored.bmp")) return false;
    }
    return true;
}
}

int main(int argc, char **argv)
{
    SDL_SetMainReady();
    if (!SDL_getenv("BALLANCE_SMOKE_SESSION")) return 2;
    CmdlineParser parser(argc, argv);
    CGameConfig config;
    config.SetRuntimeBasePath(utils::GetExecutableDirectory().CStr());
    playeroptions::ApplyPathOptions(config, parser);
    config.LoadFromIni();
    CGameConfig runtime = config;
    if (!playeroptions::ApplyRuntimeOptions(runtime, parser)) return 2;
    runtime.fullscreen = false;
    runtime.skipOpening = SDL_getenv("BALLANCE_SMOKE_OPENING") == nullptr;
    CLogger::Get().Open(runtime.GetPath(eLogPath), true);
    CLogger::Get().SetLevel(CLogger::LEVEL_DEBUG);

    VxInitializeMathEnvironment();
    CGamePlayer player;
    if (!player.Init(runtime, config)) {
        std::fprintf(stderr, "%s\n", player.GetStartupError());
        return 1;
    }
    VxInitializeMathEnvironment();
    bool ok = player.Load(runtime.GetPath(eCmoPath));
    if (ok) {
        player.Play();
        ok = CheckGame(player);
    }
    if (!ok) std::fprintf(stderr, "Player smoke failed. SDL reports %s\n", SDL_GetError());
    player.Shutdown();
    return ok ? 0 : 1;
}
