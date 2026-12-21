package com.salviapicalo.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.salviapicalo.app.core.AppContainer
import com.salviapicalo.app.core.ExecutionRouter
import com.salviapicalo.app.core.RouterExecutionResult
import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.GradioSseEvent
import com.salviapicalo.core.network.GradioSseParser
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.providers.contract.ProviderRegistry
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.StringReader

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SalviaCoreTest {

    @Test
    fun `registry loads all 14 unique providers`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context)
        val all = container.providerRegistry.all()
        assertEquals(14, all.size)
        assertEquals(14, all.map { it.metadata.id }.toSet().size)
        assertTrue(container.providerRegistry.byCapability(GenerationMode.TRY_ON).isNotEmpty())
        assertTrue(container.providerRegistry.byCapability(GenerationMode.FACE_SWAP).isNotEmpty())
        assertTrue(container.providerRegistry.byCapability(GenerationMode.STYLE_PROMPT).isNotEmpty())
    }

    @Test
    fun `gradio sse parser reads generating heartbeat and complete events`() {
        val sse = """
            event: heartbeat
            data: null

            event: generating
            data: {"step":1}

            event: complete
            data: [{"url":"https://example.com/out.png"}]
        """.trimIndent()
        val seen = mutableListOf<GradioSseEvent>()
        GradioSseParser.readTextStream(BufferedReader(StringReader(sse))) { seen.add(it) }
        assertTrue(seen.any { it is GradioSseEvent.Heartbeat })
        assertTrue(seen.any { it is GradioSseEvent.Generating })
        val complete = seen.filterIsInstance<GradioSseEvent.Complete>().single()
        assertEquals("https://example.com/out.png", complete.dataArray.getJSONObject(0).getString("url"))
    }

    @Test
    fun `url validator accepts http and https and rejects malformed schemes`() {
        assertEquals("https://api.muapi.ai/api/v1", NetworkHelpers.requireValidHttpUrl("https://api.muapi.ai/api/v1", "muapi"))
        assertEquals("http://192.168.1.5:7860", NetworkHelpers.requireValidHttpUrl("http://192.168.1.5:7860", "reactor"))
        try {
            NetworkHelpers.requireValidHttpUrl("192.168.1.5:7860", "reactor")
            fail("Expected ProviderException for missing scheme")
        } catch (e: ProviderException) {
            assertEquals(ProviderFailureKind.MISSING_BASE_URL, e.kind)
        }
    }

    @Test
    fun `http exception mapper classifies failure kinds accurately`() {
        assertEquals(ProviderFailureKind.UNAUTHORIZED, NetworkHelpers.mapHttpException("t", 401, "Bad key").kind)
        assertEquals(ProviderFailureKind.RATE_LIMITED, NetworkHelpers.mapHttpException("t", 429, "Too many").kind)
        assertEquals(ProviderFailureKind.QUOTA_EXHAUSTED, NetworkHelpers.mapHttpException("t", 402, "No credit").kind)
        assertEquals(ProviderFailureKind.MODERATION_BLOCKED, NetworkHelpers.mapHttpException("t", 400, "Blocked by safety").kind)
        assertEquals(ProviderFailureKind.SERVER_ERROR, NetworkHelpers.mapHttpException("t", 503, "Unavailable").kind)
    }

    @Test
    fun `auto smart router fails over on 429 while locked mode strictly refuses failover`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context)
        val dummyMedia = PreparedMedia(byteArrayOf(1, 2, 3), "image/jpeg", 512, 512, "AQID", "p.jpg")

        val failingPrimary = fakeProvider("p1", quality = 0.99) {
            throw ProviderException("p1", ProviderFailureKind.RATE_LIMITED, "Rate limited", 429)
        }
        val healthyBackup = fakeProvider("p2", quality = 0.80) {
            UnifiedGenerationResult("p2", "Backup", byteArrayOf(9, 8, 7), latencyMs = 120L)
        }
        val router = ExecutionRouter(
            registry = ProviderRegistry(listOf(failingPrimary, healthyBackup)),
            vault = container.vaultRepository,
            telemetry = container.telemetryRepository
        )

        // AutoSmart should silently fail over from p1 -> p2
        val autoOutcome = router.execute(
            mode = GenerationMode.TRY_ON,
            routingMode = RoutingMode.AutoSmart,
            personMedia = dummyMedia,
            referenceMedia = dummyMedia,
            prompt = "",
            garmentCategory = "upper_body",
            onProgress = {}
        )
        assertTrue(autoOutcome is RouterExecutionResult.Success)
        assertEquals("p2", (autoOutcome as RouterExecutionResult.Success).result.providerId)

        // Locked on p1 MUST NOT fail over to p2
        val lockedOutcome = router.execute(
            mode = GenerationMode.TRY_ON,
            routingMode = RoutingMode.Locked("p1"),
            personMedia = dummyMedia,
            referenceMedia = dummyMedia,
            prompt = "",
            garmentCategory = "upper_body",
            onProgress = {}
        )
        assertTrue(lockedOutcome is RouterExecutionResult.Failure)
        val failure = lockedOutcome as RouterExecutionResult.Failure
        assertTrue(failure.isLockedMode)
        assertEquals("p1", failure.providerId)
        assertEquals(listOf("p1"), failure.attemptedProviders)
    }

    private fun fakeProvider(
        id: String,
        quality: Double,
        block: suspend () -> UnifiedGenerationResult
    ): SalviaProvider = object : SalviaProvider {
        override val metadata = ProviderMetadata(
            id = id,
            displayName = id,
            shortName = id,
            category = ProviderCategory.CLOUD_BASELINE,
            capabilities = setOf(GenerationMode.TRY_ON),
            authScheme = AuthScheme.NONE_OR_CUSTOM,
            transport = TransportProtocol.BASE64_JSON_SYNC,
            defaultBaseUrl = "https://example.com",
            requiresApiKey = false,
            requiresCustomBaseUrl = false,
            requiresPublicImageUrl = false,
            qualityTierScore = quality,
            freeTierSummaryEn = "",
            freeTierSummaryFa = "",
            keyHelpUrl = "",
            keyHintEn = "",
            keyHintFa = ""
        )

        override suspend fun generate(
            request: UnifiedGenerationRequest,
            onProgress: (ProgressEvent) -> Unit
        ): UnifiedGenerationResult = block()

        override suspend fun ping(credentials: ProviderCredentials): PingResult =
            PingResult(id, true, 10L, "OK", 200)
    }
}
