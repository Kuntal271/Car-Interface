package dev.kuntal.cockpit.testing

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider

/**
 * AndroidViewModelFactory keeps the first Application it was made with in a static. Robolectric makes a new Application for every
 * test, so in a JVM that runs many tests a later test's CockpitViewModel was built on an EARLIER test's Application: its files, its
 * stores, its crash record. A device has one Application per process; [reset] puts each test back in that world. It forgets the
 * factory only when it belongs to another Application (a test that opens two screens keeps its own). Call it right before a test
 * host builds MainActivity (next to [ComposeMain.unstick]).
 */
object FreshViewModels {
    fun reset() {
        FreshProcess.reset()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val type = ViewModelProvider.AndroidViewModelFactory::class.java
        (type.declaredFields + type.declaredClasses.flatMap { it.declaredFields.toList() })
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == type }
            .forEach { f ->
                f.isAccessible = true
                val held = f.get(null) ?: return@forEach
                if (applicationOf(held) !== app) f.set(null, null)
            }
    }

    private fun applicationOf(factory: Any): Any? = factory.javaClass.declaredFields
        .firstOrNull { Application::class.java.isAssignableFrom(it.type) }
        ?.apply { isAccessible = true }?.get(factory)
}
