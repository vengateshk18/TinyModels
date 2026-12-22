package com.ai.tinymodels.data.imagegen.hub

import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.domain.model.ImageModelFamily
import com.ai.tinymodels.feature.imagegen.explicitRequest
import java.util.Locale

/** Why a Hugging Face repo can't be offered, shown on its details page. */
enum class HubImageRejection { LICENSE, TOO_LARGE, UNSUPPORTED, PARTS }

internal sealed interface HubImageVerdict {
    data class Compatible(val family: ImageModelFamily) : HubImageVerdict
    data class Rejected(val reason: HubImageRejection) : HubImageVerdict
}

internal object HubImageCandidateCheck {
    /** RAIL licenses ship inside the app, so a repo tagged with one needs no LICENSE file of its own. */
    fun bundledLicenseAsset(tag: String): String? = when (tag.lowercase(Locale.ROOT)) {
        "creativeml-openrail-m" -> ImageModelCatalog.RAIL_M_ASSET
        "openrail++" -> ImageModelCatalog.RAIL_PP_M_ASSET
        else -> null
    }

    /** True when the repo's license tag is one TinyModels can show (or a LICENSE file must back it). */
    fun allowsLicense(tag: String?): Boolean = tag?.lowercase(Locale.ROOT) in licenses

    fun verdict(tensors: List<GgufTensor>, hints: List<String>): HubImageVerdict {
        fun rejected(reason: HubImageRejection) = HubImageVerdict.Rejected(reason)
        val unet = tensors.map { it.name.removePrefix("model.diffusion_model.") }
        if (unet.any { it.startsWith("double_blocks.") || it.startsWith("img_in.") }) {
            return rejected(HubImageRejection.UNSUPPORTED)
        }
        val keys = tensors.filter { it.name.startsWith("model.diffusion_model.") && it.name.endsWith("attn2.to_k.weight") }
        if (keys.isEmpty()) return rejected(HubImageRejection.UNSUPPORTED)
        // SDXL-class UNets (2048-wide text context, pooled-embedding inputs) need far more RAM than phones have.
        if (unet.any { "label_emb" in it || "add_embedding" in it } || keys.any { it.shape.firstOrNull() == 2048L }) {
            return rejected(HubImageRejection.TOO_LARGE)
        }
        if (keys.any { it.shape.firstOrNull() != 768L }) return rejected(HubImageRejection.UNSUPPORTED)
        val hasClip = tensors.any {
            it.name.startsWith("cond_stage_model.") && "token_embedding" in it.name &&
                it.name.endsWith(".weight") && it.shape.size == 2
        }
        val hasDecoder = tensors.any {
            (it.name.startsWith("first_stage_model.decoder.") || it.name.startsWith("first_stage_model.taesd_decoder.")) &&
                it.name.endsWith(".weight") && it.shape.size >= 2
        }
        if (!hasClip || !hasDecoder) return rejected(HubImageRejection.PARTS)
        val terms = hints.flatMap { it.lowercase(Locale.ROOT).split(Regex("[^a-z0-9]+")) }.toSet()
        // Only the bundled SDXS manifest has a verified tiny-AE/UNet recipe today.
        // Names are not reliable architecture evidence for an unknown distilled checkpoint.
        if (terms.any { it in setOf("turbo", "sdxl", "sdxs") }) return rejected(HubImageRejection.UNSUPPORTED)
        return HubImageVerdict.Compatible(if ("lcm" in terms) ImageModelFamily.SD15_LCM else ImageModelFamily.SD15)
    }

    val repoPattern = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,95}/[A-Za-z0-9][A-Za-z0-9_.-]{0,95}")
    val revisionPattern = Regex("[a-fA-F0-9]{40}")
    val digestPattern = Regex("[a-fA-F0-9]{64}")
    private val filePattern = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,118}\\.gguf")
    private val forbidden = setOf("lora", "controlnet", "ip-adapter", "inpainting", "img2img", "not-for-all-audiences", "nsfw", "image-to-image")
    private val licenses = setOf("creativeml-openrail-m", "openrail", "openrail++", "apache-2.0", "mit", "cc-by-4.0")

    fun checkedRepo(id: String, tags: List<String>, gated: Boolean, disabled: Boolean): String? {
        val normalized = tags.map { it.lowercase(Locale.ROOT) }
        if (!repoPattern.matches(id) || ".." in id || gated || disabled || explicitRequest(id) ||
            normalized.any { it in forbidden || it.removePrefix("pipeline_tag:") in forbidden }) return null
        return normalized.singleOrNull { it.startsWith("license:") }
            ?.removePrefix("license:")?.takeIf { it in licenses }
    }

    fun isWeight(name: String): Boolean =
        filePattern.matches(name) && ".." !in name && !explicitRequest(name) &&
            listOf("lora", "controlnet", "ip-adapter", "mmproj", "inpaint", "vae", "turbo")
                .none { it in name.lowercase(Locale.ROOT) }

    /**
     * RAM for an untested file: the measured need of the tested model of the same family, plus
     * the extra weights beyond that model's file size, rounded up to 64 MiB. Never less than measured.
     */
    fun minRamMb(family: ImageModelFamily, sizeBytes: Long): Int {
        val (baseBytes, baseMb) = if (family == ImageModelFamily.SDXS) 682_847_200L to 6_144 else 1_763_578_176L to 7_168
        val extraMb = ((sizeBytes - baseBytes).coerceAtLeast(0L) + MIB - 1) / MIB
        return (((baseMb + extraMb) + 63) / 64 * 64).toInt()
    }

    private const val MIB = 1_048_576L

    fun family(tensors: List<GgufTensor>, hints: List<String>): ImageModelFamily? =
        (verdict(tensors, hints) as? HubImageVerdict.Compatible)?.family
}
