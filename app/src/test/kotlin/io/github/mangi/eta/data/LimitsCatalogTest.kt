package io.github.mangi.eta.data

import io.github.mangi.eta.data.model.LimitCatalog
import io.github.mangi.eta.data.repository.LimitsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 限额目录与回退行为：默认值必须与改造前一致，且任何异常取值都不能越界。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LimitsCatalogTest {

    @Test
    fun everyKeyIsUnique() {
        val keys = LimitCatalog.ALL.map { it.key }
        assertEquals(keys.size, keys.distinct().size)
    }

    @Test
    fun defaultsStayInsideTheirOwnRange() {
        LimitCatalog.ALL.forEach { definition ->
            assertTrue(
                "${definition.key} 默认值越界",
                definition.defaultValue in definition.minValue..definition.maxValue,
            )
        }
    }

    @Test
    fun rangesAreOrdered() {
        LimitCatalog.ALL.forEach { definition ->
            assertTrue(
                "${definition.key} 范围非法",
                definition.minValue <= definition.maxValue,
            )
        }
    }

    @Test
    fun clampKeepsValueInsideRange() {
        val definition = LimitCatalog.find(LimitCatalog.SUBAGENT_OUTPUT_CHARS)!!
        assertEquals(definition.minValue, definition.clamp(definition.minValue - 10_000))
        assertEquals(definition.maxValue, definition.clamp(definition.maxValue + 10_000))
        val inside = (definition.minValue + definition.maxValue) / 2
        assertEquals(inside, definition.clamp(inside))
    }

    @Test
    fun unknownKeyResolvesToZero() {
        assertEquals(0, LimitsRepository.limit("no.such.limit"))
    }

    @Test
    fun untouchedLimitFallsBackToCatalogDefault() {
        val definition = LimitCatalog.find(LimitCatalog.SUBAGENT_MAX_STEPS)!!
        assertEquals(definition.defaultValue, LimitsRepository.limit(LimitCatalog.SUBAGENT_MAX_STEPS))
    }

    @Test
    fun everyCatalogGroupHasEntries() {
        LimitCatalog.groups().forEach { group ->
            assertTrue("分组 $group 为空", LimitCatalog.inGroup(group).isNotEmpty())
        }
    }
}
