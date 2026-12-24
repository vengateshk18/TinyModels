package com.ai.tinymodels.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT as DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED as DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED as ENABLED
import android.os.Build
import androidx.annotation.RequiresApi
import com.ai.tinymodels.R

internal enum class LauncherIcon(
    val previewRes: Int,
    val componentName: String,
) {
    CLASSIC(R.mipmap.ic_launcher, "com.ai.tinymodels.MainActivity"),
    MIDNIGHT(R.mipmap.ic_launcher_midnight, "com.ai.tinymodels.LauncherMidnight"),
    PORCELAIN(R.mipmap.ic_launcher_porcelain, "com.ai.tinymodels.LauncherPorcelain"),
    STARLIGHT(R.mipmap.ic_launcher_starlight, "com.ai.tinymodels.LauncherStarlight"),
    CHRISTMAS(R.mipmap.ic_launcher_christmas, "com.ai.tinymodels.LauncherChristmas"),
}

internal class LauncherIcons(
    private val readState: (LauncherIcon) -> Int,
    private val writeState: (LauncherIcon, Int) -> Unit,
    private val writeStates: ((Map<LauncherIcon, Int>) -> Unit)?,
) {
    constructor(context: Context) : this(LauncherComponents(context))

    private constructor(components: LauncherComponents) : this(
        readState = components::get,
        writeState = components::set,
        writeStates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            components::setAtomically
        } else {
            null
        },
    )

    fun current(): LauncherIcon = synchronized(componentLock) {
        try {
            LauncherIcon.entries.firstOrNull { it != LauncherIcon.CLASSIC && readState(it) == ENABLED }
                ?: LauncherIcon.CLASSIC
        } catch (_: RuntimeException) {
            LauncherIcon.CLASSIC
        }
    }

    fun select(icon: LauncherIcon): Boolean = synchronized(componentLock) {
        try {
            val previous = LauncherIcon.entries.associateWith(readState)
            // Classic is enabled by default. All other components default to disabled.
            val desired = buildMap {
                put(icon, if (icon == LauncherIcon.CLASSIC) DEFAULT else ENABLED)
                for (other in LauncherIcon.entries) {
                    if (other != icon) put(other, if (other == LauncherIcon.CLASSIC) DISABLED else DEFAULT)
                }
            }
            val changes = desired.filter { (component, state) -> previous.getValue(component) != state }
            if (changes.isNotEmpty()) {
                if (writeStates != null) writeStates(changes) else applyIndividually(changes, previous)
            }
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun applyIndividually(changes: Map<LauncherIcon, Int>, previous: Map<LauncherIcon, Int>) {
        val applied = mutableListOf<LauncherIcon>()
        try {
            // The selected component comes first so a launcher entry stays available.
            for ((icon, state) in changes) {
                writeState(icon, state)
                applied += icon
            }
        } catch (failure: RuntimeException) {
            for (icon in applied.asReversed()) {
                try {
                    writeState(icon, previous.getValue(icon))
                } catch (rollbackFailure: RuntimeException) {
                    failure.addSuppressed(rollbackFailure)
                    // Leave the replacement enabled if a previous component cannot be restored.
                    break
                }
            }
            throw failure
        }
    }

    private companion object {
        val componentLock = Any()
    }
}

/**
 * Holds the icon the user picked until the app is in the background.
 *
 * Switching icons disables the component the running screen belongs to, and Android closes an
 * activity whose component is disabled. Doing it while the app is visible looks like a crash
 * (the screen vanishes with no dialog and no log), so the change waits for [flush] from onStop.
 */
internal class PendingLauncherIcon(private val apply: (LauncherIcon) -> Boolean) {
    @Volatile
    var icon: LauncherIcon? = null
        private set

    @Synchronized
    fun request(icon: LauncherIcon) {
        this.icon = icon
    }

    /** Applies the requested icon, if any. A failed change is dropped, not retried on every stop. */
    @Synchronized
    fun flush(): Boolean {
        val requested = icon ?: return false
        icon = null
        return apply(requested)
    }
}

/** The one pending change shared by the Appearance screen and the activity's onStop. */
internal object PendingLauncherIconHolder {
    @Volatile
    private var instance: PendingLauncherIcon? = null

    fun of(context: Context): PendingLauncherIcon {
        val app = context.applicationContext
        return instance ?: synchronized(this) {
            instance ?: PendingLauncherIcon { LauncherIcons(app).select(it) }.also { instance = it }
        }
    }
}

private class LauncherComponents(context: Context) {
    private val packageName = context.packageName
    private val packageManager = context.packageManager

    fun get(icon: LauncherIcon): Int = packageManager.getComponentEnabledSetting(component(icon))

    fun set(icon: LauncherIcon, state: Int) {
        packageManager.setComponentEnabledSetting(component(icon), state, PackageManager.DONT_KILL_APP)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun setAtomically(changes: Map<LauncherIcon, Int>) {
        packageManager.setComponentEnabledSettings(changes.map { (icon, state) ->
            PackageManager.ComponentEnabledSetting(component(icon), state, PackageManager.DONT_KILL_APP)
        })
    }

    private fun component(icon: LauncherIcon) = ComponentName(packageName, icon.componentName)
}
