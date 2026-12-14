package dev.kuntal.cockpit.settings

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull

/** Every piece of text the Compose tree shows under [root]: what a driver can read, for "does it say X" checks without ui-test. */
fun screenText(root: View): List<String> {
    val out = mutableListOf<String>()
    fun walk(n: SemanticsNode) {
        n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
        n.config.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
        n.children.forEach(::walk)
    }
    fun find(v: View) {
        if (v is ViewRootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode)
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
    }
    find(root)
    return out
}
