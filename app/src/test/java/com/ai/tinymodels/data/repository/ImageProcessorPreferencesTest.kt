package com.ai.tinymodels.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImageProcessorPreferencesTest {
    @get:Rule val temp = TemporaryFolder()
    @Test fun defaultsToCpuAndPersistsExplicitChoiceAcrossRepositoryRestarts() = runTest {
        val file = File(temp.root, "processor.preferences_pb")
        val dispatcher = StandardTestDispatcher(testScheduler)
        fun repo(scope: CoroutineScope) = SettingsRepositoryImpl(PreferenceDataStoreFactory.create(scope = scope) { file }, scope)
        val scope1 = CoroutineScope(SupervisorJob() + dispatcher)
        val first = repo(scope1)
        assertFalse(first.getSettings().imagePreferVulkan)
        first.setImagePreferVulkan(true)
        assertTrue(first.getSettings().imagePreferVulkan)
        scope1.coroutineContext.job.cancelAndJoin()
        val scope2 = CoroutineScope(SupervisorJob() + dispatcher)
        val second = repo(scope2)
        assertTrue(second.getSettings().imagePreferVulkan)
        second.setImagePreferVulkan(false)
        scope2.coroutineContext.job.cancelAndJoin()
        val scope3 = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            assertFalse(repo(scope3).getSettings().imagePreferVulkan)
        } finally {
            scope3.coroutineContext.job.cancelAndJoin()
        }
    }
}
