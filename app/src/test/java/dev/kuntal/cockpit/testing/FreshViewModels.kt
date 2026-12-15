package dev.kuntal.cockpit.testing

import androidx.lifecycle.ViewModelProvider

/**
 * AndroidViewModelFactory keeps the first Application it was made with in a static. Robolectric makes a new Application for every
 * test, so in a JVM that runs many tests a later test's CockpitViewModel was built on an EARLIER test's Application: its files, its
 * stores, its crash record. A device has one Application per process; [reset] puts each test back in that world. Call it right
 * before a test host builds MainActivity (next to [ComposeMain.unstick]).
 */
object FreshViewModels {
    fun reset() {
        val type = ViewModelProvider.AndroidViewModelFactory::class.java
        (type.declaredFields + type.declaredClasses.flatMap { it.declaredFields.toList() })
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == type }
            .forEach { it.isAccessible = true; it.set(null, null) }
    }
}
