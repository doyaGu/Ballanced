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
    auto query = reinterpret_cast<decltype(&GetThreadSelectedCpuSets)>(
        GetProcAddress(GetModuleHandleW(L"kernel32.dll"), "GetThreadSelectedCpuSets"));
    if (!query) GTEST_SKIP();
    ULONG ids[player_scheduling::PreferredCores::Capacity], count = 0;
    HANDLE thread = GetCurrentThread();
    ASSERT_TRUE(query(thread, ids, player_scheduling::PreferredCores::Capacity, &count));
    if (count) GTEST_SKIP();
    {
        player_scheduling::ScopedPreferredCores preferred;
        if (!preferred.Apply()) GTEST_SKIP();
        ASSERT_TRUE(query(thread, ids, player_scheduling::PreferredCores::Capacity, &count));
        EXPECT_GT(count, 0u);
        player_scheduling::ScopedPreferredCores nested;
        EXPECT_FALSE(nested.Apply());
    }
    ASSERT_TRUE(query(thread, ids, player_scheduling::PreferredCores::Capacity, &count));
    EXPECT_EQ(0u, count);
}
#endif
