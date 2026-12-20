#include "FrameTiming.h"
#include "GamePlayer.h"
#include "PreferredCores.h"
#include "XArray.h"
#include <SDL3/SDL.h>
#include <cstdio>

bool MeasureFrameTiming(CGamePlayer &player, const char *scene)
{
    const char *mode = SDL_getenv("BALLANCE_SMOKE_FRAME_TIMING");
    if (!mode) return true;

    XArray<Uint64> intervals;
    intervals.Reserve(65536);
    const Uint64 frequency = SDL_GetPerformanceFrequency();
    Uint64 elapsed = 0;
    int focused = 0;
    {
        const bool prefer = !SDL_strcmp(mode, "preferred");
        if (!prefer && SDL_strcmp(mode, "system")) {
            return SDL_SetError("Unsupported frame timing mode: %s", mode);
        }
#ifdef BALLANCE_HAS_CPU_SETS
        player_scheduling::ScopedPreferredCores preferred;
        if (prefer && !preferred.Apply())
            return SDL_SetError("Preferred CPU sets unavailable for frame timing");
#else
        if (prefer) return SDL_SetError("Preferred CPU sets require Windows CPU set support");
#endif

        // Warm up without the smoke harness's usual SDL_Delay between updates.
        const Uint64 warmup = SDL_GetPerformanceCounter();
        while (SDL_GetPerformanceCounter() - warmup < frequency)
            if (!player.Update()) return SDL_SetError("Player stopped during %s warmup", scene);

        const Uint64 start = SDL_GetPerformanceCounter();
        Uint64 previous = start;
        while (elapsed < 5 * frequency) {
            if (!player.Update()) return SDL_SetError("Player stopped during %s timing", scene);
            const Uint64 now = SDL_GetPerformanceCounter();
            intervals.PushBack(now - previous);
            previous = now;
            elapsed = now - start;
            if (SDL_GetKeyboardFocus()) ++focused;
        }
    }
    intervals.Sort();
    const int count = intervals.Size();
    const Uint64 p99 = intervals[count - count / 100 - 1];
    std::printf("Frame timing %s mode=%s frames=%d focused=%d fps=%.1f p99_us=%.2f\n",
                scene, mode, count, focused, double(count) * frequency / elapsed, double(p99) * 1e6 / frequency);
    return true;
}
