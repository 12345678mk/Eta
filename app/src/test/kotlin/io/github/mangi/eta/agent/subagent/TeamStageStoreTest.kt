package io.github.mangi.eta.agent.subagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 团队阶段协议：依赖、快照、写入归属与验收证据的纯逻辑覆盖。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TeamStageStoreTest {
    private val key = "conversation-team-stage-test"

    @Before
    fun setUp() {
        TeamStageStore.reset(key)
    }

    @Test
    fun dependencyMustBeCommittedBeforeDispatch() {
        assertEquals(listOf("plan"), TeamStageStore.missingInputs(key, listOf("plan")))

        TeamStageStore.commit(key, TeamStageArtifact("plan", "analyst", "计划正文"))

        assertTrue(TeamStageStore.missingInputs(key, listOf("plan")).isEmpty())
    }

    @Test
    fun failedArtifactDoesNotSatisfyDependency() {
        TeamStageStore.commit(key, TeamStageArtifact("build", "builder", "构建失败", succeeded = false))

        assertEquals(listOf("build"), TeamStageStore.missingInputs(key, listOf("build")))
    }

    @Test
    fun materialOnlyCarriesRequestedCommittedStages() {
        TeamStageStore.commit(key, TeamStageArtifact("plan", "analyst", "PLAN-BODY"))
        TeamStageStore.commit(key, TeamStageArtifact("private", "analyst", "PRIVATE-BODY"))

        val material = TeamStageStore.renderMaterial(key, listOf("plan"))

        assertTrue(material.contains("PLAN-BODY"))
        assertFalse(material.contains("PRIVATE-BODY"))
        assertTrue(material.startsWith("<delivered_material>"))
    }

    @Test
    fun sameStageOverlappingScopesAreRejected() {
        assertNull(TeamStageStore.registerScopes(key, "build", "builder-a", listOf("app/src")))
        assertNull(TeamStageStore.registerScopes(key, "build", "builder-b", listOf("docs")))

        assertNotNull(TeamStageStore.registerScopes(key, "build", "builder-c", listOf("app/src/main")))
    }

    @Test
    fun differentStagesMayReuseTheSameScope() {
        assertNull(TeamStageStore.registerScopes(key, "build", "builder-a", listOf("app/src")))
        assertNull(TeamStageStore.registerScopes(key, "repair", "builder-a", listOf("app/src")))
    }

    @Test
    fun writesOutsideDeclaredScopeAreRejected() {
        TeamStageStore.registerScopes(key, "build", "builder-a", listOf("app/src"))

        assertNull(TeamStageStore.scopeViolation(key, "builder-a", "app/src/main/Foo.kt"))
        assertNull(TeamStageStore.scopeViolation(key, "builder-a", "app/src"))
        assertNotNull(TeamStageStore.scopeViolation(key, "builder-a", "docs/readme.md"))
        assertNotNull(TeamStageStore.scopeViolation(key, "builder-a", "../etc/passwd"))
    }

    @Test
    fun memberWithoutDeclaredScopeIsNotRestricted() {
        TeamStageStore.registerScopes(key, "build", "builder-a", listOf("app/src"))

        assertNull(TeamStageStore.scopeViolation(key, "reviewer", "any/path.txt"))
    }

    @Test
    fun ambiguousScopesAreDropped() {
        assertNull(TeamStageStore.normalizeScope("app/../etc"))
        assertNull(TeamStageStore.normalizeScope("app/*"))
        assertEquals("app/src", TeamStageStore.normalizeScope("/app/src/"))
    }

    @Test
    fun verificationRequiresEvidence() {
        assertTrue(
            TeamStageVerification.passed(
                """{"status":"pass","evidence":["assembleDebug 产物在 app/build/outputs"]}""",
            ),
        )
        assertFalse(TeamStageVerification.passed("""{"status":"pass","evidence":[]}"""))
        assertFalse(TeamStageVerification.passed("""{"status":"fail","evidence":["x"]}"""))
        assertFalse(TeamStageVerification.passed("看起来没问题"))
    }

    @Test
    fun verdictIsParsedFromFencedJsonWithProse() {
        val raw = "先说明\n```json\n{\"status\":\"blocked\",\"evidence\":[],\"issues\":[\"没有真机\"]}\n```\n收尾"

        val verdict = requireNotNull(TeamStageVerification.parse(raw))

        assertEquals("blocked", verdict.status)
        assertEquals(listOf("没有真机"), verdict.issues)
        assertTrue(TeamStageVerification.annotateIfFailed(raw).startsWith("[执行层：验收未通过"))
    }

    @Test
    fun verifyStageNamesAreRecognised() {
        assertTrue(TeamStageVerification.requiresVerdict("verify"))
        assertTrue(TeamStageVerification.requiresVerdict("ACCEPT"))
        assertTrue(TeamStageVerification.requiresVerdict("build-verify"))
        assertFalse(TeamStageVerification.requiresVerdict("build"))
    }

    @Test
    fun beginTurnClearsPreviousStageLedger() {
        TeamStageStore.commit(key, TeamStageArtifact("plan", "analyst", "上一轮的计划"))

        TeamStageStore.beginTurn(key)

        assertEquals(listOf("plan"), TeamStageStore.missingInputs(key, listOf("plan")))
    }
}
