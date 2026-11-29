package com.ai.tinymodels.feature.home

import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.feature.home.model.RecommendedModel

/** Short parameter-count label used in UI; `-` when unknown. */
val RecommendedModel.parameterCountLabel: String
    get() = parameterCountBillion?.let { billion ->
        val trimmed = if (billion % 1.0 == 0.0) "%.0f".format(billion) else "%.1f".format(billion)
        "${trimmed}B"
    } ?: "-"

/**
 * Curated catalog of `.litertlm` and `.gguf` models for on-device inference.
 *
 * All entries are UNGATED — they download anonymously, with no Hugging Face
 * account, token, or license click-through. (Every official Gemma checkpoint
 * is gated by Google's Gemma license, so Gemma was dropped from the catalog.)
 *
 * Deliberately avoided:
 *  - All Gemma checkpoints (270M … E4B) — gated; anonymous downloads get 401.
 *  - `litert-community/Qwen2.5-0.5B-Instruct` — ships only .task/.tflite,
 *    no .litertlm container (this runtime loads .litertlm only).
 *  - `litert-community/DeepSeek-R1-Distill-Qwen-7B` — exceeds the 2.5 GB cap.
 */
object RecommendedModels {

    val SMALL = RecommendedModel(
        tierRes = R.string.model_tier_small,
        modelId = "gbpeck/Qwen3-0.6B-litertlm-jinja",
        fileName = "Qwen3-0.6B.litertlm",
        sizeBytes = 613_442_992L,
        displayNameRes = R.string.model_name_qwen3_0_6b,
        hfUrl = "https://huggingface.co/gbpeck/Qwen3-0.6B-litertlm-jinja",
        parameterCountBillion = 0.6
    )

    val MEDIUM = RecommendedModel(
        tierRes = R.string.model_tier_medium,
        modelId = "litert-community/DeepSeek-R1-Distill-Qwen-1.5B",
        fileName = "DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm",
        sizeBytes = 1_833_451_520L,
        displayNameRes = R.string.model_name_deepseek_r1_1_5b,
        hfUrl = "https://huggingface.co/litert-community/DeepSeek-R1-Distill-Qwen-1.5B",
        parameterCountBillion = 1.5
    )

    val HIGH = RecommendedModel(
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

    /** All tiers, ordered Small → High. */
    val all: List<RecommendedModel> = listOf(SMALL, MEDIUM, HIGH)

    /**
     * Picks the best tier for this device:
     *  1. RAM tier: ≥ 6 GB AI-RAM → High; ≥ 2.5 GB → Medium; else Small.
     *  2. RAM guard: `size × 1.25 + 400 MB` must fit current available RAM,
     *     matching `ModelManager`'s pre-load memory check.
     *  3. Storage guard: if free storage < size × 1.1, drop one tier and retry.
     */
    fun pickForDevice(availableRamForAiMb: Long, freeStorageBytes: Long): RecommendedModel? {
        val ramTier = when {
            availableRamForAiMb >= 6000 -> HIGH
            availableRamForAiMb >= 2500 -> MEDIUM
            else -> SMALL
        }
        // Fall down the tiers until RAM and storage both fit.
        var candidate = ramTier
        while (candidate !== SMALL &&
            (!fitsRam(candidate, availableRamForAiMb) || !fitsStorage(candidate, freeStorageBytes))
        ) {
            candidate = all[maxOf(0, all.indexOf(candidate) - 1)]
        }
        return if (fitsRam(candidate, availableRamForAiMb) && fitsStorage(candidate, freeStorageBytes)) {
            candidate
        } else {
            null
        }
    }

    private const val BYTES_PER_MB = 1024L * 1024L
    private const val SYSTEM_RESERVE_BYTES = 400L * BYTES_PER_MB
    private const val RAM_SAFETY_MULTIPLIER = 1.25

    private fun fitsRam(model: RecommendedModel, availableRamForAiMb: Long): Boolean {
        val availableBytes = availableRamForAiMb.coerceAtLeast(0L) * BYTES_PER_MB
        val requiredBytes = (model.sizeBytes * RAM_SAFETY_MULTIPLIER).toLong()
        return availableBytes - requiredBytes >= SYSTEM_RESERVE_BYTES
    }

    private fun fitsStorage(model: RecommendedModel, freeStorageBytes: Long): Boolean =
        freeStorageBytes >= model.sizeBytes * 1.1
}
