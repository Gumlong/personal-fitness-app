package com.personalfitness.app.assistant

import com.personalfitness.app.data.WeightRecord
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutSet
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantTrainingSummaryTest {
    private val start = LocalDate.of(2026, 12, 1)
    private val end = start.plusDays(6)
    private val range = start..end

    @Test
    fun countsSameDayStrengthAndCardioSeparatelyAndShowsMissingDuration() {
        val entries = listOf(
            WorkoutEntry(1, end, WorkoutKind.STRENGTH, "训练标题", 45 * 60L, "私人备注"),
            WorkoutEntry(2, end, WorkoutKind.CARDIO, "私人路线"),
            WorkoutEntry(3, start, WorkoutKind.REST, "休息标记", 60L),
            WorkoutEntry(4, start.minusDays(1), WorkoutKind.CARDIO, "区间外记录", 60L),
        )

        val summary = requireNotNull(buildAssistantTrainingSummary(entries, emptyList(), range, false))

        assertTrue(summary.contains("$start 至 $end"))
        assertTrue(summary.contains("合计：2 次 · 已记录时长 45 分钟 · 1 次未填时长"))
        assertTrue(summary.contains("力量：1 次 · 已记录时长 45 分钟"))
        assertTrue(summary.contains("有氧：1 次 · 1 次未填时长"))
        listOf("私人备注", "训练标题", "私人路线", "休息标记", "区间外记录").forEach { excluded ->
            assertFalse(summary.contains(excluded))
        }
    }

    @Test
    fun groupsRenamedExercisesAndLegacySetsByTheExistingHistoryRules() {
        val entries = listOf(
            WorkoutEntry(1, start, WorkoutKind.STRENGTH, "训练", sets = listOf(
                WorkoutSet("旧卧推", 20.0, 12, "bench"),
                WorkoutSet(" 旧卧推 ", 20.0, 12),
                WorkoutSet("旧卧推", 5.0, 20, "bench", isWarmup = true),
            )),
            WorkoutEntry(2, end, WorkoutKind.STRENGTH, "训练", sets = listOf(
                WorkoutSet("卧推", 25.0, 8, "bench"),
                WorkoutSet("卧推", 15.0, 10, "other"),
            )),
        )

        val summary = requireNotNull(buildAssistantTrainingSummary(entries, emptyList(), range, false))

        assertEquals(2, summary.lineSequence().count { it == "卧推" })
        assertTrue(summary.contains("卧推\n$end · 1 组：25 kg × 8 次\n$start · 2 组：20 kg × 12 次 × 2 组"))
        assertTrue(summary.contains("$end · 1 组：15 kg × 10 次"))
        assertFalse(summary.contains("5 kg × 20 次"))
    }

    @Test
    fun summarizesCardioMetricsWithoutTreatingThemAsStrengthSets() {
        val entry = WorkoutEntry(
            date = end,
            kind = WorkoutKind.CARDIO,
            title = "爬坡训练",
            sets = listOf(
                WorkoutSet("跑步机爬坡", null, 0, inclinePercent = 8.5, paceSecondsPerKm = 390),
                WorkoutSet("跑步机慢走", null, 0, speedKmh = 4.5),
                WorkoutSet("旧跑步记录", 12.5, 8),
            ),
        )

        val summary = requireNotNull(buildAssistantTrainingSummary(listOf(entry), emptyList(), range, false))

        assertTrue(summary.contains("有氧：1 次"))
        assertTrue(summary.contains("跑步机爬坡 · 坡度 8.5% · 速度 9.23 km/h"))
        assertTrue(summary.contains("跑步机慢走 · 速度 4.5 km/h"))
        assertFalse(summary.contains("旧跑步记录"))
        assertFalse(summary.contains("12.5 kg"))
        assertFalse(summary.contains("重量未填 × 0 次"))
    }

    @Test
    fun includesOnlyOptedInWeightsFromTheInclusiveRange() {
        val entries = listOf(WorkoutEntry(1, start, WorkoutKind.STRENGTH, "训练"))
        val weights = listOf(
            WeightRecord(start.minusDays(1), 99.0),
            WeightRecord(end, 69.6),
            WeightRecord(start, 70.4),
        )

        val excluded = requireNotNull(buildAssistantTrainingSummary(entries, weights, range, false))
        val included = requireNotNull(buildAssistantTrainingSummary(entries, weights, range, true))

        assertFalse(excluded.contains("体重"))
        assertTrue(included.contains("体重趋势 · 2 条记录"))
        assertTrue(included.contains("$start · 70.4 kg\n$end · 69.6 kg"))
        assertTrue(included.contains("区间变化 · -0.8 kg"))
        assertFalse(included.contains("99 kg"))
    }

    @Test
    fun hidesEmptySummaryButAllowsExplicitWeightOnlyPreview() {
        val rest = listOf(WorkoutEntry(1, start, WorkoutKind.REST, "休息"))
        val weights = listOf(WeightRecord(start, 70.4))

        assertNull(buildAssistantTrainingSummary(rest, weights, range, false))
        assertNull(buildAssistantTrainingSummary(rest, emptyList(), range, true))
        val included = requireNotNull(buildAssistantTrainingSummary(rest, weights, range, true))
        assertTrue(included.contains("该区间暂无完训记录"))
        assertTrue(included.contains("$start · 70.4 kg"))
        assertTrue(included.contains("仅有一次体重记录，无法计算区间变化"))
    }
}
