package com.ai.tinymodels.feature.home

import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.feature.home.model.RecommendedModel

val RecommendedModel.parameterCountLabel: String
    get() = parameterCountBillion?.let { billion ->
        when {
            billion < 1.0 -> "${(billion * 1_000).toInt()}M"
            billion % 1.0 == 0.0 -> "${billion.toInt()}B"
            else -> "${"%.1f".format(billion)}B"
        }
    } ?: "-"

enum class ModelFit {
    FITS, NEEDS_RAM, NEEDS_STORAGE, NEEDS_RAM_AND_STORAGE, NEEDS_EXCELLENT_DEVICE
}

data class ModelOption(val model: RecommendedModel, val fit: ModelFit)

/** Public, ungated LiteRT-LM downloads curated for first-run chat. */
object RecommendedModels {

    val LIQUID_230M = liteRtModel(
        R.string.model_tier_small, "litert-community/LFM2.5-230M",
        "LFM2.5-230M_int4.litertlm", 176_816_128L, R.string.model_name_lfm25_230m, 0.23
    )
    val LIQUID_350M = liteRtModel(
        R.string.model_tier_small, "litert-community/LFM2.5-350M",
        "LFM2.5-350M_int4.litertlm", 247_808_000L, R.string.model_name_lfm25_350m, 0.35
    )
    val LIQUID_1_2B = liteRtModel(
        R.string.model_tier_medium, "litert-community/LFM2.5-1.2B-Instruct",
        "LFM2.5-1.2B-Instruct_int4_gpu.litertlm", 736_220_768L, R.string.model_name_lfm25_1_2b, 1.2
    )
    val GEMMA_E2B = liteRtModel(
        R.string.model_tier_medium, "litert-community/gemma-4-E2B-it-litert-lm",
        "gemma-4-E2B-it.litertlm", 2_588_147_712L, R.string.model_name_gemma4_e2b, 2.0
    )
    val GEMMA_E4B = liteRtModel(
        R.string.model_tier_high, "litert-community/gemma-4-E4B-it-litert-lm",
        "gemma-4-E4B-it.litertlm", 3_659_530_240L, R.string.model_name_gemma4_e4b, 4.0
    )

    val all = listOf(LIQUID_230M, LIQUID_350M, LIQUID_1_2B, GEMMA_E2B, GEMMA_E4B)

    // Keep pending downloads started on earlier versions resumable on Home.
    internal val LEGACY_QWEN_4B = RecommendedModel(
        tierRes = R.string.model_tier_high,
        modelId = "unsloth/Qwen3.5-4B-GGUF",
        fileName = "Qwen3.5-4B-Q4_K_M.gguf",
        sizeBytes = 2_740_937_888L,
        displayNameRes = R.string.model_name_qwen3_5_4b,
        hfUrl = "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF",
        parameterCountBillion = 4.0,
        format = ModelFormat.GGUF,
        libraryName = "llama.cpp"
    )
    internal val resumable = all + listOf(
        liteRtModel(
            R.string.model_tier_small, "gbpeck/Qwen3-0.6B-litertlm-jinja",
            "Qwen3-0.6B.litertlm", 613_442_992L, R.string.model_name_qwen3_0_6b, 0.6
        ),
        liteRtModel(
            R.string.model_tier_medium, "litert-community/DeepSeek-R1-Distill-Qwen-1.5B",
            "DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm", 1_833_451_520L,
            R.string.model_name_deepseek_r1_1_5b, 1.5
        ),
        LEGACY_QWEN_4B
    )

    fun pickForDevice(capability: AiCapability, availableRamForAiMb: Long, freeStorageBytes: Long): RecommendedModel? =
        defaultModel(capability, optionsForDevice(capability, availableRamForAiMb, freeStorageBytes))

    internal fun defaultModel(capability: AiCapability, options: List<ModelOption>): RecommendedModel? {
        // E4B remains opt-in even if it fits. The capability level measures RAM,
        // and cannot tell us whether this phone can run the heavier model quickly.
        val preferred = when (capability) {
            AiCapability.EXCELLENT, AiCapability.GOOD -> GEMMA_E2B
            AiCapability.LIMITED -> LIQUID_1_2B
            AiCapability.LOW, AiCapability.UNKNOWN -> LIQUID_350M
        }
        return options.take(all.indexOf(preferred) + 1)
            .lastOrNull { it.fit == ModelFit.FITS }
            ?.model
    }

    internal fun optionsForDevice(
        capability: AiCapability,
        availableRamForAiMb: Long,
        freeStorageBytes: Long
    ): List<ModelOption> = all.map { model ->
        val needsRam = availableRamForAiMb * BYTES_PER_MB < (model.sizeBytes * 1.25).toLong() + SYSTEM_RESERVE_BYTES
        val needsSpace = freeStorageBytes < model.sizeBytes * 1.1
        val fit = when {
            needsRam && needsSpace -> ModelFit.NEEDS_RAM_AND_STORAGE
            needsRam -> ModelFit.NEEDS_RAM
            needsSpace -> ModelFit.NEEDS_STORAGE
            model == GEMMA_E4B && capability != AiCapability.EXCELLENT -> ModelFit.NEEDS_EXCELLENT_DEVICE
            else -> ModelFit.FITS
        }
        ModelOption(model, fit)
    }

    private fun liteRtModel(
        tier: Int,
        repo: String,
        file: String,
        bytes: Long,
        name: Int,
        parameters: Double
    ) = RecommendedModel(tier, repo, file, bytes, name, "https://huggingface.co/$repo", parameters)

    private const val BYTES_PER_MB = 1024L * 1024L
    private const val SYSTEM_RESERVE_BYTES = 400L * BYTES_PER_MB
}
