package com.ai.tinymodels.data.imagegen.hub

import com.ai.tinymodels.domain.model.ImageModelFamily
import org.junit.Assert.*
import org.junit.Test

class HubImageCandidateCheckTest {
    @Test fun onlyCompletePhoneCompatibleDiffusionCheckpointsQualify() {
        fun tensors(context: Long) = listOf(
            GgufTensor("model.diffusion_model.input_blocks.1.1.transformer_blocks.0.attn2.to_k.weight", listOf(context, 320)),
            GgufTensor("cond_stage_model.transformer.text_model.embeddings.token_embedding.weight", listOf(768, 49408)),
            GgufTensor("first_stage_model.decoder.conv_in.weight", listOf(3, 3, 4, 512)),
        )
        assertEquals(ImageModelFamily.SD15, HubImageCandidateCheck.family(tensors(768), emptyList()))
        assertNull(HubImageCandidateCheck.family(tensors(1024), emptyList()))
        assertNull(HubImageCandidateCheck.family(tensors(768).dropLast(1), emptyList()))
        assertNull(HubImageCandidateCheck.family(tensors(768) + GgufTensor("double_blocks.0.weight", listOf(1)), emptyList()))
    }

    @Test fun rejectionsExplainWhyAHeaderCannotRun() {
        fun sd(context: Long, vararg extra: GgufTensor) = listOf(
            GgufTensor("model.diffusion_model.input_blocks.1.1.transformer_blocks.0.attn2.to_k.weight", listOf(context, 320)),
            GgufTensor("cond_stage_model.transformer.text_model.embeddings.token_embedding.weight", listOf(768, 49408)),
            GgufTensor("first_stage_model.decoder.conv_in.weight", listOf(3, 3, 4, 512)),
        ) + extra
        assertEquals(HubImageVerdict.Compatible(ImageModelFamily.SD15), HubImageCandidateCheck.verdict(sd(768), emptyList()))
        assertEquals(HubImageVerdict.Compatible(ImageModelFamily.SD15_LCM),
            HubImageCandidateCheck.verdict(sd(768), listOf("dreamshaper8_lcm_q8_0.gguf")))
        assertEquals(HubImageVerdict.Rejected(HubImageRejection.TOO_LARGE), HubImageCandidateCheck.verdict(sd(2048), emptyList()))
        assertEquals(HubImageVerdict.Rejected(HubImageRejection.TOO_LARGE),
            HubImageCandidateCheck.verdict(sd(768, GgufTensor("model.diffusion_model.label_emb.0.0.weight", listOf(2816, 1280))), emptyList()))
        assertEquals(HubImageVerdict.Rejected(HubImageRejection.UNSUPPORTED), HubImageCandidateCheck.verdict(sd(1024), emptyList()))
        assertEquals(HubImageVerdict.Rejected(HubImageRejection.UNSUPPORTED),
            HubImageCandidateCheck.verdict(listOf(GgufTensor("double_blocks.0.img_attn.qkv.weight", listOf(3072, 9216))), emptyList()))
        assertEquals(HubImageVerdict.Rejected(HubImageRejection.PARTS), HubImageCandidateCheck.verdict(sd(768).take(1), emptyList()))
    }

    @Test fun memoryGrowsWithTheExtraWeightsNotByWholeHalfGigabytes() {
        val base = 1_763_578_176L
        assertEquals(7_168, HubImageCandidateCheck.minRamMb(ImageModelFamily.SD15, base))
        assertEquals(7_168, HubImageCandidateCheck.minRamMb(ImageModelFamily.SD15, 1_500_000_000L))
        // MeinaMix Q8_0 is ~36 MiB bigger than the tested SD 1.5 Q8: it needs ~36 MiB more, rounded to 64 MiB.
        assertEquals(7_232, HubImageCandidateCheck.minRamMb(ImageModelFamily.SD15, 1_801_707_872L))
        assertEquals(7_616, HubImageCandidateCheck.minRamMb(ImageModelFamily.SD15_LCM, 2_213_675_712L))
        assertEquals(6_144, HubImageCandidateCheck.minRamMb(ImageModelFamily.SDXS, 682_847_200L))
    }

    @Test fun railLicensesFallBackToTheTextsShippedWithTheApp() {
        assertEquals(com.ai.tinymodels.core.imagegen.ImageModelCatalog.RAIL_M_ASSET,
            HubImageCandidateCheck.bundledLicenseAsset("creativeml-openrail-m"))
        assertEquals(com.ai.tinymodels.core.imagegen.ImageModelCatalog.RAIL_PP_M_ASSET,
            HubImageCandidateCheck.bundledLicenseAsset("openrail++"))
        assertNull(HubImageCandidateCheck.bundledLicenseAsset("mit"))
        assertNull(HubImageCandidateCheck.bundledLicenseAsset("openrail"))
    }

    @Test fun filtersReposAndFilesBeforeRangeRequests() {
        val tags = listOf("license:mit", "gguf")
        assertEquals("mit", HubImageCandidateCheck.checkedRepo("owner/valid", tags, false, false))
        assertNull(HubImageCandidateCheck.checkedRepo("owner/valid", tags, true, false))
        assertNull(HubImageCandidateCheck.checkedRepo("owner/valid", tags, false, true))
        assertNull(HubImageCandidateCheck.checkedRepo("owner/valid", tags + "not-for-all-audiences", false, false))
        assertNull(HubImageCandidateCheck.checkedRepo("owner/valid", tags + "lora", false, false))
        assertNull(HubImageCandidateCheck.checkedRepo("owner/valid", listOf("license:other"), false, false))
        assertNull(HubImageCandidateCheck.checkedRepo("owner/../weights", tags, false, false))
        assertTrue(HubImageCandidateCheck.isWeight("weights-q4.gguf"))
        assertFalse(HubImageCandidateCheck.isWeight("model.safetensors"))
        assertFalse(HubImageCandidateCheck.isWeight("with-vae-q4.gguf"))
    }
}
