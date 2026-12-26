#include <gtest/gtest.h>
#include "PreferredCores.h"

#ifdef BALLANCE_HAS_CPU_SETS
TEST(FrameTimingCpuSetsTest, KeepsAllTopRankedCoresAndTheirSiblings) {
    SYSTEM_CPU_SET_INFORMATION sets[8] = {};
    for (unsigned i = 0; i < 8; ++i) {
        sets[i].Size = sizeof(sets[i]);
        sets[i].Type = CpuSetInformation;
        sets[i].CpuSet.CoreIndex = BYTE(i / 2);
        sets[i].CpuSet.Id = 17 + i;
        sets[i].CpuSet.EfficiencyClass = i < 6 ? 1 : 0;
        sets[i].CpuSet.SchedulingClass = i < 2 ? 1 : 2;
    }
    const auto selected = player_scheduling::SelectCores(sets, sizeof(sets));
    ASSERT_EQ(4u, selected.count);
    for (unsigned i = 0; i < selected.count; ++i)
        EXPECT_EQ(19u + i, selected.ids[i]);
    sets[0].CpuSet.SchedulingClass = sets[1].CpuSet.SchedulingClass = 2;
    EXPECT_EQ(0u, player_scheduling::SelectCores(sets, sizeof(sets)).count);
}

TEST(FrameTimingCpuSetsTest, RejectsPartialOrReservedTopologies) {
    SYSTEM_CPU_SET_INFORMATION sets[2] = {};
    for (unsigned i = 0; i < 2; ++i) {
        sets[i].Size = sizeof(sets[i]);
        sets[i].Type = CpuSetInformation;
        sets[i].CpuSet.CoreIndex = BYTE(i);
        sets[i].CpuSet.SchedulingClass = BYTE(i);
    }
    ASSERT_EQ(1u, player_scheduling::SelectCores(sets, sizeof(sets)).count);
    EXPECT_EQ(0u, player_scheduling::SelectCores(sets, sizeof(sets) - 1).count);
    sets[1].CpuSet.Allocated = 1;
    EXPECT_EQ(0u, player_scheduling::SelectCores(sets, sizeof(sets)).count);
    sets[1].CpuSet.Allocated = 0;
    sets[1].CpuSet.Group = 1;
    EXPECT_EQ(0u, player_scheduling::SelectCores(sets, sizeof(sets)).count);
    sets[1].CpuSet.Group = 0;
    sets[1].Size = 0;
    EXPECT_EQ(0u, player_scheduling::SelectCores(sets, sizeof(sets)).count);
}

TEST(FrameTimingCpuSetsTest, RestoresThreadSelectionOnExit) {
    using player_scheduling::PreferredCores;
    const HANDLE thread = GetCurrentThread();
    const HANDLE process = GetCurrentProcess();
    PreferredCores original;
    ASSERT_TRUE(GetThreadSelectedCpuSets(thread, original.ids, original.Capacity, &original.count));

    DWORD_PTR allowed = 0, system = 0;
    GROUP_AFFINITY affinity = {};
    ULONG defaults = 0;
    ASSERT_TRUE(GetProcessAffinityMask(process, &allowed, &system));
    ASSERT_TRUE(GetThreadGroupAffinity(thread, &affinity));
    ASSERT_TRUE(GetProcessDefaultCpuSets(process, nullptr, 0, &defaults));

    SYSTEM_CPU_SET_INFORMATION sets[PreferredCores::Capacity];
    ULONG bytes = 0;
    const BOOL fits = GetSystemCpuSetInformation(sets, sizeof(sets), &bytes, process, 0);
    if (!fits)
        ASSERT_EQ(ERROR_INSUFFICIENT_BUFFER, GetLastError());
    ASSERT_GT(bytes, 0u);

    PreferredCores expected;
    if (fits && !original.count && !defaults && allowed == system &&
        !affinity.Group && affinity.Mask == allowed)
        expected = player_scheduling::SelectCores(sets, bytes);

    // Uniform and restricted hosts must retain the existing selection.
    const PreferredCores &active = expected.count ? expected : original;
    {
        player_scheduling::ScopedPreferredCores preferred;
        ASSERT_EQ(expected.count != 0, preferred.Apply());
        PreferredCores selected;
        ASSERT_TRUE(GetThreadSelectedCpuSets(thread, selected.ids, selected.Capacity, &selected.count));
        ASSERT_EQ(active.count, selected.count);
        for (ULONG i = 0; i < active.count; ++i)
            EXPECT_EQ(active.ids[i], selected.ids[i]);

        player_scheduling::ScopedPreferredCores nested;
        EXPECT_FALSE(nested.Apply());
    }
    PreferredCores restored;
    ASSERT_TRUE(GetThreadSelectedCpuSets(thread, restored.ids, restored.Capacity, &restored.count));
    ASSERT_EQ(original.count, restored.count);
    for (ULONG i = 0; i < original.count; ++i)
        EXPECT_EQ(original.ids[i], restored.ids[i]);
}
#endif
