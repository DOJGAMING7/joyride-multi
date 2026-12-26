package inc.`fun`.joyride.art

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import android.widget.LinearLayout
import inc.`fun`.joyride.Compat
import inc.`fun`.joyride.R
import kotlin.math.roundToInt

/** v0.3.3 locked design system: 4dp grid, 12dp cards, 4dp inputs, 24dp pills. */
internal object D {
    const val BG = 0xff121212.toInt()
    const val SURFACE = 0xff1e1e1e.toInt()
    const val ELEVATED = 0xff2a2a2a.toInt()
    const val PRIMARY = 0xff2196f3.toInt()
    const val SUCCESS = 0xff34c759.toInt()
    const val WARNING = 0xffffd600.toInt()
    const val ERROR = 0xffff5252.toInt()
    const val TEXT = 0xffffffff.toInt()
    const val MUTED = 0xffb0b0b0.toInt()
    const val DIM = 0xff808080.toInt()
    const val OVERLAY = 0xcc000000.toInt()
    const val DIVIDER = 0xff2e2e2e.toInt()
    val MONO = Typeface.create("monospace", Typeface.NORMAL)
}

internal fun Context.screenCard(build: LinearLayout.() -> Unit) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(12), dp(12), dp(12), dp(12))
    background = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(D.SURFACE)
        setStroke(1, D.DIVIDER)
    }
    build()
}

internal fun Context.screenText(value: CharSequence, size: Float = 14f,
                                color: Int = D.TEXT, mono: Boolean = false): TextView =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.START
        includeFontPadding = false
        setLineSpacing(dp(2).toFloat(), 1f)
        if (mono) typeface = D.MONO else typeface = Compat.typeface(500)
    }

internal fun Context.screenButton(value: String, primary: Boolean = false, tap: () -> Unit) =
    Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 14f
        typeface = Compat.typeface(600)
        setTextColor(if (primary) Color.BLACK else D.TEXT)
        stateListAnimator = null
        minimumHeight = dp(40)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(if (primary) D.PRIMARY else D.ELEVATED)
            setStroke(1, if (primary) D.PRIMARY else D.DIVIDER)
        }
        setOnClickListener { tap() }
    }

internal fun Context.screenChip(value: String, tap: () -> Unit) = TextView(this).apply {
    text = value
    textSize = 12f
    typeface = Compat.typeface(600)
    setTextColor(D.TEXT)
    gravity = Gravity.CENTER
    setPadding(dp(12), dp(6), dp(12), dp(6))
    background = GradientDrawable().apply {
        cornerRadius = dp(24).toFloat()
        setColor(D.ELEVATED)
        setStroke(1, D.DIVIDER)
    }
    minimumHeight = dp(32)
    setOnClickListener { tap() }
}

internal fun Context.screenInput(hint: String, multiline: Boolean = false) = EditText(this).apply {
    this.hint = hint
    setHintTextColor(D.DIM)
    setTextColor(D.TEXT)
    textSize = 14f
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
        if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
    if (multiline) { minLines = 3; maxLines = 8 }
    else isSingleLine = true
    setPadding(dp(12), dp(10), dp(12), dp(10))
    background = GradientDrawable().apply {
        cornerRadius = dp(4).toFloat()
        setColor(D.ELEVATED)
        setStroke(1, D.DIVIDER)
    }
}

/** Standard scrollable v0.3.3 screen with header and vertical body. */
internal fun Context.screenRoot(title: String, onBack: () -> Unit,
                                build: LinearLayout.() -> Unit): ScrollView {
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPagePadding(top = dp(8))
        addView(ImageButton(this@screenRoot).apply {
            setImageResource(R.drawable.back)
            contentDescription = "Back"
            background = null
            setOnClickListener { onBack() }
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = -dp(12) })
        addView(screenText(title, 22f, D.TEXT).apply { typeface = Compat.typeface(700) },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
        build()
    }
    return ScrollView(this).apply {
        setBackgroundColor(D.BG)
        addView(body, MATCH_PARENT, WRAP_CONTENT)
    }
}
