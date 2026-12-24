package com.ai.tinymodels.core.imagegen

import org.junit.Assert.*
import com.ai.tinymodels.domain.model.ImageModelFamily
import org.junit.Test

class ImageModelCatalogTest {
    @Test fun aRecognizedImageNameWithAnotherModelsSizeIsNotSilentlyRerouted() {
        val known = ImageModelCatalog.entries.take(2).map { it.files.single() }
        assertNull(ImageModelCatalog.forImport(known[0].name, known[1].sizeBytes))
    }

    @Test fun verifiedDeviceCandidateIsSingleCheckpointAndDownloadsUnderRailPlusPlus() {
        val model = checkNotNull(ImageModelCatalog.find(ImageModelCatalog.SDXS_ID))
        assertTrue(model.validate().isSuccess)
        assertEquals(512, model.defaultWidth)
        assertEquals(512, model.defaultHeight)
        assertEquals(1, model.maxSteps)
        assertEquals(1f, model.defaultGuidance)
        assertEquals("Open RAIL++-M", model.license)
        assertEquals(682_847_200L, model.files.single().sizeBytes)
        assertEquals(
            "409ab23582ee074c6b9d5395784fc0741b0599fb9d138686c69087c71678eb6a",
            model.files.single().sha256,
        )
        assertEquals(model, ImageModelCatalog.downloadable(model.id))
        assertNull(ImageModelCatalog.downloadable("https://unreviewed.invalid/model.gguf"))
        val choice = ImageModelCatalog.downloadChoices(8192).single { it.manifest.id == model.id }
        // Both the GGUF conversion and the upstream IDKiro model are tagged openrail++ on Hugging Face.
        assertEquals(listOf("licenses/image-model/creative-ml-open-rail-pp-m.txt"), choice.license.documents.map { it.assetPath })
        assertTrue(choice.license.sourcePageUrl.endsWith("/tree/3144d898d61492f8382ffcabec055733fc5b2a0e"))
        assertNull("Only the measured model may claim a time", choice.measuredSeconds)
    }

    @Test fun importCanOnlyMatchReviewedSizeAndSuffix() {
        val model = checkNotNull(ImageModelCatalog.find(ImageModelCatalog.SDXS_ID))
        val file = model.files.single()
        assertEquals(model, ImageModelCatalog.forImport("device-copy.GGUF", file.sizeBytes))
        assertNull(ImageModelCatalog.forImport("unknown-size.gguf", null))
        assertNull(ImageModelCatalog.forImport("chat.gguf", file.sizeBytes - 1))
        assertNull(ImageModelCatalog.forImport("model.zip", file.sizeBytes))
        assertNull(ImageModelCatalog.forImport("model.safetensors", null))
    }
    @Test fun slowDownloadHasPinnedSourceAndVersionedLicenseAndConservativeMemoryGate() {
        val lcm = ImageModelCatalog.downloadChoices(8192).single { it.manifest.id == ImageModelCatalog.LCM_ID }
        assertTrue(lcm.fitsMemory)
        assertTrue(lcm.isSlow)
        assertEquals(174, lcm.measuredSeconds)
        assertNotEquals(ImageModelCatalog.SDXS_ID, lcm.manifest.id)
        assertFalse(ImageModelCatalog.downloadChoices(6144).single { it.manifest.id == ImageModelCatalog.LCM_ID }.fitsMemory)
        assertEquals(2, lcm.license.documents.size)
        assertTrue(lcm.license.sourcePageUrl.contains("51eb5bc23f22957f6aa2f4b821972500024f316b"))
        val file = lcm.manifest.files.single()
        assertEquals(1_801_604_880L, file.sizeBytes)
        assertEquals("84dcd46827cf0d82efe6a440e635603c2482da47adcca8ebf563e33f0c7d524f", file.sha256)
        assertNull(ImageModelCatalog.authorizedDownload(lcm.manifest.id, null))
        assertNull(ImageModelCatalog.authorizedDownload(lcm.manifest.id, "stale-terms"))
        assertEquals(lcm.manifest, ImageModelCatalog.authorizedDownload(lcm.manifest.id, lcm.license.id))
        assertNull(ImageModelCatalog.authorizedDownload(ImageModelCatalog.SDXS_ID, lcm.license.id))
    }

    @Test fun everyDownloadIsPinnedToAReviewedRevisionWithExactBytesAndDigest() {
        val expected = mapOf(
            ImageModelCatalog.SDXS_ID to Triple(
                "https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF/resolve/3144d898d61492f8382ffcabec055733fc5b2a0e/sdxs-512-tinySDdistilled_Q8_0.gguf",
                682_847_200L, "409ab23582ee074c6b9d5395784fc0741b0599fb9d138686c69087c71678eb6a",
            ),
            ImageModelCatalog.TINY_SD_ID to Triple(
                "https://huggingface.co/turingevo/tiny-sd-gguf/resolve/d976090b0a421c99575e2d4ff0c2b12ab234146e/segmind_tiny-sd-q8_0.gguf",
                853_972_416L, "f23cd08965d55fc0887da4146a4f0785850037420f73b7347b62eeb4be13a300",
            ),
            ImageModelCatalog.DREAMSHAPER_LCM_ID to Triple(
                "https://huggingface.co/haven-ai-companion/dreamshaper8-lcm-gguf/resolve/56ac67e016b599c1eaf5be04e68980ff6bbdfa32/DreamShaper8_LCM_q8_0.gguf",
                1_802_206_336L, "dd06826d1eca711efa38190395a5ee949d0427fc6422c39433358a815e5b066c",
            ),
            ImageModelCatalog.SD15_ID to Triple(
                "https://huggingface.co/second-state/stable-diffusion-v1-5-GGUF/resolve/031b5f5df991f511b3f5fa8fed6d99048ababb69/stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                1_763_578_176L, "d0555243938c62faeefb4ac93f6c7a053ad373a4290c5256bce229aeb193bf94",
            ),
        )
        val choices = ImageModelCatalog.downloadChoices(16384).associateBy { it.manifest.id }
        assertEquals(expected.keys + ImageModelCatalog.LCM_ID, choices.keys)
        for ((id, file) in expected) {
            val choice = checkNotNull(choices[id])
            val checkpoint = choice.manifest.files.single()
            assertEquals(file.first, checkpoint.downloadUrl)
            assertEquals(file.second, checkpoint.sizeBytes)
            assertEquals(file.third, checkpoint.sha256)
            assertTrue(choice.license.sourcePageUrl, choice.license.sourcePageUrl.contains(file.first.substringAfter("resolve/").substringBefore('/')))
            assertNull("Only the measured model may claim a time", choice.measuredSeconds)
            assertEquals(choice.manifest, ImageModelCatalog.authorizedDownload(id, choice.license.id))
        }
    }

    @Test fun everyEntryValidatesAndShipsReadableLicenseDocuments() {
        val assets = java.io.File("src/main/assets")
        for (model in ImageModelCatalog.entries) {
            assertTrue(model.id, model.validate().isSuccess)
            assertTrue(model.id, ImageModelCatalog.profile(model.id) != null)
        }
        for (choice in ImageModelCatalog.downloadChoices(16384)) {
            assertTrue(choice.license.documents.isNotEmpty())
            for (document in choice.license.documents) {
                assertTrue(document.assetPath, java.io.File(assets, document.assetPath).isFile)
            }
        }
        assertEquals(ImageModelCatalog.entries.size, ImageModelCatalog.entries.map { it.id }.toSet().size)
        assertEquals(
            ImageModelCatalog.entries.size,
            ImageModelCatalog.entries.map { it.files.single().sizeBytes }.toSet().size,
        )
    }

    @Test fun lowerMemoryPhonesGetTheTinyModelAndStepRangesMatchEachFamily() {
        val tiny = checkNotNull(ImageModelCatalog.find(ImageModelCatalog.TINY_SD_ID))
        assertEquals(ImageModelFamily.SD15_TINY, tiny.family)
        assertEquals("euler_a", tiny.defaultSampler)
        assertTrue(ImageModelCatalog.downloadChoices(5632).single { it.manifest.id == tiny.id }.fitsMemory)
        val dreamshaper = checkNotNull(ImageModelCatalog.find(ImageModelCatalog.DREAMSHAPER_LCM_ID))
        assertEquals(ImageModelFamily.SD15_LCM, dreamshaper.family)
        assertEquals("lcm", dreamshaper.defaultSampler)
        assertEquals(listOf(4, 6, 8), listOf(dreamshaper.minSteps, dreamshaper.defaultSteps, dreamshaper.maxSteps))
        val sd15 = checkNotNull(ImageModelCatalog.find(ImageModelCatalog.SD15_ID))
        assertEquals(ImageModelFamily.SD15, sd15.family)
        assertTrue(sd15.defaultGuidance > 1f)
    }
}
