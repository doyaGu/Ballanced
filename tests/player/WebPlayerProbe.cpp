// Compiled only for the browser smoke harness. Observe the real game state
// without changing its timing, loading a level or injecting engine events.
#include "GamePlayer.h"
#include <emscripten.h>

void ReportWebFrame(CGamePlayer &player)
{
    auto *ctx = player.GetCKContext();
    auto *render = player.GetRenderContext();
    auto *camera = render->GetAttachedCamera();
    const char *name = camera ? camera->GetName() : nullptr;
    int level = 0;
    if (auto *data = static_cast<CKDataArray *>(ctx->GetObjectByNameAndClass("CurrentLevel", CKCID_DATAARRAY)))
        data->GetElementValue(0, 0, &level);
    auto find = [&](const char *id) {
        return static_cast<CK3dEntity *>(ctx->GetObjectByNameAndParentClass(id, CKCID_3DENTITY, nullptr));
    };
    VxVector position(0.f, 0.f, 0.f), pixel(-1.f, -1.f, 0.f);
    auto *ball = find(level == 13 ? "Ball_Stone" : "Ball_Wood");
    if (ball) ball->GetPosition(&position);
    if (auto *pick = find("I_Zone_SuDu_Pick")) {
        VxVector center = pick->GetBoundingBox(TRUE).GetCenter();
        render->Transform(&pixel, &center, pick);
    }
    auto *input = static_cast<CKInputManager *>(ctx->GetManagerByGuid(INPUT_MANAGER_GUID));
    Vx2DVector cursor(0.f, 0.f);
    Vx2DVector absolute(0.f, 0.f);
    CKBYTE buttons[4]{};
    if (input) {
        input->GetMousePosition(cursor, FALSE);
        input->GetMousePosition(absolute, TRUE);
        render->ScreenToClient(&absolute);
        input->GetMouseButtonsState(buttons);
    }
    EM_ASM({
        Module.frame = ({camera: UTF8ToString($0), level: $1, visible: !!$2,
            x: $3, z: $4, pickX: $5, pickY: $6, width: $7, height: $8, mouseX: $9, mouseY: $10,
            absoluteX: $11, absoluteY: $12, buttons: $13,
            ticks: (Module.frame?.ticks || 0) + 1});
    }, name ? name : "", level, ball && ball->IsVisible(), position.x, position.z, pixel.x, pixel.y,
       render->GetWidth(), render->GetHeight(), cursor.x, cursor.y, absolute.x, absolute.y, buttons[0]);
}
