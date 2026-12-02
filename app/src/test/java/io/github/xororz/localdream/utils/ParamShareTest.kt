package io.github.xororz.localdream.utils

import io.github.xororz.localdream.data.GenerationMode
import io.github.xororz.localdream.ui.screens.GenerationParameters
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParamShareTest {
    private val params = GenerationParameters(
        steps = 8,
        cfg = 1f,
        seed = 1655751299L,
        prompt = "1girl, red dress",
        negativePrompt = "lowres",
        generationTime = null,
        width = 832,
        height = 1216,
        runOnCpu = false,
        denoiseStrength = 0.75f,
        scheduler = "lcm",
        mode = GenerationMode.INPAINT,
    )
    private val allFields = ParamShareField.entries.toSet()

    private fun build(pretty: Boolean = true) = ParamShare.buildJson(
        params = params,
        modelId = "illustrious_v16_dmd2",
        fields = allFields,
        modelName = "Illustrious v16 DMD2",
        inpaintBlendFix = true,
        pretty = pretty,
    )

    @Test
    fun roundTripKeepsValuesAndContext() {
        val imported = ParamShare.tryDecode(build())!!
        assertEquals("1girl, red dress", imported.prompt)
        assertEquals("lowres", imported.negativePrompt)
        assertEquals(8, imported.steps)
        assertEquals(1f, imported.cfg)
        assertEquals(1655751299L, imported.seed)
        assertEquals("lcm", imported.scheduler)
        assertEquals(0.75f, imported.denoiseStrength!!, 1e-6f)
        assertEquals(GenerationMode.INPAINT, imported.mode)
        assertEquals("illustrious_v16_dmd2", imported.modelId)
        assertEquals("Illustrious v16 DMD2", imported.modelName)
        assertEquals(832, imported.width)
        assertEquals(1216, imported.height)
        assertEquals(true, imported.inpaintBlendFix)
        assertTrue(imported.adjusted.isEmpty())
    }

    @Test
    fun plainJsonIsPrettyAndCarriesTheFormatNote() {
        val json = build()
        assertTrue(json.contains("\n"))
        assertTrue(JSONObject(json).getString("_about").contains("scheduler"))
    }

    @Test
    fun base64RoundTripUsesCompactJson() {
        val payload = ParamShare.encodeForClipboard(build(), useBase64 = true)
        assertTrue(payload.startsWith("LDPARAMS:"))
        assertEquals(8, ParamShare.tryDecode(payload)!!.steps)
    }

    @Test
    fun importsJsonWrappedInChatReplyAndCodeFence() {
        val reply = "Sure, here are the updated parameters:\n```json\n${build()}\n```\nEnjoy!"
        assertEquals("1girl, red dress", ParamShare.tryDecode(reply)!!.prompt)
    }

    @Test
    fun clampsOutOfRangeValues() {
        val json = JSONObject(build()).apply {
            put("steps", 80)
            put("cfg", 0.5)
            put("denoise_strength", 1.4)
        }.toString()
        val imported = ParamShare.tryDecode(json)!!
        assertEquals(50, imported.steps)
        assertEquals(1f, imported.cfg)
        assertEquals(1f, imported.denoiseStrength)
        assertEquals(
            setOf(ParamShareField.STEPS, ParamShareField.CFG, ParamShareField.DENOISE_STRENGTH),
            imported.adjusted,
        )
    }

    @Test
    fun dropsUnknownSchedulerAndNegativeSeed() {
        val json = JSONObject(build()).apply {
            put("scheduler", "ddim")
            put("seed", -5)
        }.toString()
        val imported = ParamShare.tryDecode(json)!!
        assertNull(imported.scheduler)
        assertEquals("ddim", imported.droppedScheduler)
        assertNull(imported.seed)
        assertTrue(imported.droppedSeed)
        assertFalse(ParamShareField.SCHEDULER in imported.availableFields())
    }

    @Test
    fun readsUpstreamPayloadWithoutForkKeys() {
        val upstream = """{"_localdream_params":true,"v":1,"model_id":"x","prompt":"cat","steps":20,"cfg":7.0,"scheduler":"dpm"}"""
        val imported = ParamShare.tryDecode(upstream)!!
        assertEquals("cat", imported.prompt)
        assertEquals(20, imported.steps)
        assertNull(imported.width)
        assertNull(imported.inpaintBlendFix)
    }

    @Test
    fun regionsRoundTripAndPaintedAreNotApplicable() {
        val strips = io.github.xororz.localdream.data.RegionsInfo("columns", listOf(0.25f, 0.75f), listOf("a cat", "a dog"))
        val json = ParamShare.buildJson(params.copy(regions = strips), "m", allFields, pretty = true)
        val imported = ParamShare.tryDecode(json)!!
        assertEquals("columns", imported.regions!!.layout)
        assertEquals(listOf("a cat", "a dog"), imported.regions!!.prompts)
        assertEquals(0.25f, imported.regions!!.ratios[0], 1e-3f)
        assertTrue(ParamShareField.REGIONS in imported.availableFields())

        val painted = io.github.xororz.localdream.data.RegionsInfo("painted", prompts = listOf("sky"))
        val importedPainted = ParamShare.tryDecode(ParamShare.buildJson(params.copy(regions = painted), "m", allFields))!!
        assertEquals("painted", importedPainted.regions!!.layout)
        assertFalse(ParamShareField.REGIONS in importedPainted.availableFields())
    }

    @Test
    fun regionWeightsRoundTripAndClamp() {
        val strips = io.github.xororz.localdream.data.RegionsInfo(
            "rows",
            listOf(0.5f, 0.5f),
            listOf("sky", "sea"),
            weights = listOf(1.5f, 0.5f),
        )
        val imported = ParamShare.tryDecode(ParamShare.buildJson(params.copy(regions = strips), "m", allFields))!!
        assertEquals(listOf(1.5f, 0.5f), imported.regions!!.weights)

        val json = JSONObject(ParamShare.buildJson(params.copy(regions = strips), "m", allFields))
        json.getJSONObject("regions").put("weights", org.json.JSONArray(listOf(5.0, -1.0)))
        assertEquals(listOf(2f, 0f), ParamShare.tryDecode(json.toString())!!.regions!!.weights)
    }

    @Test
    fun invalidRegionsAreIgnored() {
        val json = JSONObject(build()).apply {
            put("regions", JSONObject().put("layout", "diagonal").put("prompts", org.json.JSONArray(listOf("x"))))
        }.toString()
        assertNull(ParamShare.tryDecode(json)!!.regions)
    }

    @Test
    fun ignoresJsonWithoutIdentityKey() {
        assertNull(ParamShare.tryDecode("""{"prompt":"cat","steps":20}"""))
        assertNull(ParamShare.tryDecode("just some text"))
        assertNotNull(ParamShare.tryDecode(build(pretty = false)))
    }
}
