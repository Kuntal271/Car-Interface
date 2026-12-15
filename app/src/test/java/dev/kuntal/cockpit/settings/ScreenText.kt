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

/** Every text node under [root] with its node, for where-and-how checks (bounds, overflow). */
fun textNodes(root: View): List<Pair<String, SemanticsNode>> {
    val out = mutableListOf<Pair<String, SemanticsNode>>()
    fun walk(n: SemanticsNode) {
        n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text to n }
        n.children.forEach(::walk)
    }
    fun find(v: View) {
        if (v is ViewRootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode)
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
    }
    find(root)
    return out
}

/** Whether the text was cut (an ellipsis, or clipped by its width or lines): what the driver reads is not all of it. */
fun cut(node: SemanticsNode): Boolean {
    val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    return results.any { it.hasVisualOverflow || it.isLineEllipsized(it.lineCount - 1) }
}
