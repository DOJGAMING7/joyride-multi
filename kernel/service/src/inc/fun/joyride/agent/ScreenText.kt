package inc.`fun`.joyride.agent

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** A numbered, compact description of one window. It also lets models without vision use a phone. */
internal class ScreenText(val listing: String, val nodes: Map<Int, AccessibilityNodeInfo>) {
    companion object {
        private const val MAX_ITEMS = 140
        private const val MAX_NODES = 2500
        private const val BUDGET_MS = 1500L

        /** Rectangles are reported in picture pixels, the same space as the screenshot. */
        fun read(root: AccessibilityNodeInfo?, screen: Rect, width: Int, height: Int): ScreenText {
            val lines = StringBuilder()
            val nodes = LinkedHashMap<Int, AccessibilityNodeInfo>()
            val until = SystemClock.uptimeMillis() + BUDGET_MS
            var visited = 0
            val box = Rect()

            fun visit(node: AccessibilityNodeInfo, covered: Boolean) {
                if (++visited > MAX_NODES || nodes.size >= MAX_ITEMS || SystemClock.uptimeMillis() > until) return
                if (!node.isVisibleToUser) return
                node.getBoundsInScreen(box)
                val shown = box.intersect(screen) && box.width() > 1 && box.height() > 1
                val acts = node.isClickable || node.isLongClickable || node.isEditable || node.isCheckable || node.isScrollable
                val label = if (acts && !node.isScrollable) label(node) else own(node)
                // A label inside a button is already part of that button's line.
                val listed = shown && (acts || (label.isNotEmpty() && !covered))
                if (listed) {
                    val id = nodes.size + 1
                    nodes[id] = node
                    val sx = width.toFloat() / screen.width()
                    val sy = height.toFloat() / screen.height()
                    lines.append('[').append(id).append("] ").append(role(node))
                    if (label.isNotEmpty()) lines.append(" \"").append(label).append('"')
                    state(node, lines)
                    lines.append(" at ").append((box.exactCenterX() * sx).toInt()).append(',')
                        .append((box.exactCenterY() * sy).toInt()).append('\n')
                }
                val inside = covered || (listed && acts && !node.isScrollable && label.isNotEmpty())
                for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, inside) }
            }
            if (root != null) visit(root, false)
            if (nodes.size >= MAX_ITEMS) lines.append("(More items exist. Scroll to see them.)\n")
            return ScreenText(lines.toString().trimEnd(), nodes)
        }

        private fun squeeze(value: CharSequence?) =
            value?.toString()?.replace(Regex("\\s+"), " ")?.replace('"', '\'')?.trim()?.take(120).orEmpty()

        private fun own(node: AccessibilityNodeInfo): String {
            // A password never leaves the phone, not even as dots.
            if (node.isPassword) return ""
            return squeeze(node.text).ifEmpty { squeeze(node.contentDescription) }
        }

        private fun label(node: AccessibilityNodeInfo): String {
            val direct = own(node)
            if (direct.isNotEmpty() || node.isPassword || node.isEditable) return direct
            val parts = mutableListOf<String>()
            fun collect(parent: AccessibilityNodeInfo, depth: Int) {
                for (i in 0 until parent.childCount) {
                    if (parts.size >= 4) return
                    val child = parent.getChild(i) ?: continue
                    if (!child.isVisibleToUser) continue
                    own(child).takeIf { it.isNotEmpty() }?.let(parts::add)
                    if (depth < 4) collect(child, depth + 1)
                }
            }
            collect(node, 0)
            return parts.distinct().joinToString(", ").take(120)
        }

        private fun role(node: AccessibilityNodeInfo): String {
            val name = node.className?.toString().orEmpty().substringAfterLast('.')
            return when {
                node.isPassword -> "password field"
                node.isEditable -> "text field"
                name.endsWith("Switch") || name.endsWith("ToggleButton") -> "switch"
                name.endsWith("CheckBox") -> "checkbox"
                name.endsWith("RadioButton") -> "radio"
                name.endsWith("SeekBar") -> "slider"
                node.isScrollable -> "scroll area"
                name.endsWith("Button") -> "button"
                node.isClickable -> if (name.contains("Image")) "image button" else "item"
                name.contains("Image") -> "image"
                else -> "text"
            }
        }

        private fun state(node: AccessibilityNodeInfo, out: StringBuilder) {
            @Suppress("DEPRECATION") // The replacement only exists on the newest releases.
            if (node.isCheckable) out.append(if (node.isChecked) " (on)" else " (off)")
            if (node.isSelected) out.append(" (selected)")
            if (node.isFocused && node.isEditable) out.append(" (typing here)")
            if (node.isEditable && node.isShowingHintText) out.append(" (empty, hint)")
            if (!node.isEnabled) out.append(" (disabled)")
        }
    }
}
