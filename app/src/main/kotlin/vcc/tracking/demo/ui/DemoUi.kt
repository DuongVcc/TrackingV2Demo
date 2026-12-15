package vcc.tracking.demo.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlin.math.roundToInt

/**
 * Giao diện của app demo, dựng bằng code cho gọn (không liên quan SDK). Code gọi SDK nằm trong `MainActivity` và
 * `DetailActivity`; app thật dùng layout XML / Compose của mình.
 */
internal class DemoUi(private val activity: Activity) {

    /** Card đã có ít nhất một chức năng (chức năng sau thêm đường kẻ phân cách). */
    private val cardsWithAction = HashSet<LinearLayout>()

    /** Kiểu gửi của một event, hiện thành nhãn màu cạnh tên chức năng. */
    enum class Send(val label: String, val bg: Int, val fg: Int) {
        NOW("gửi ngay", 0xFFE3F4E8.toInt(), 0xFF1B6B34.toInt()),
        BATCH("theo lô", 0xFFECEEF3.toInt(), 0xFF4A4F5C.toInt()),
        NONE("không gửi event", 0xFFE8EEFF.toInt(), 0xFF2D46A8.toInt()),
    }

    fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).roundToInt()

    /**
     * Khung màn: thanh tiêu đề màu ở trên, nội dung cuộn bên dưới. Trả về (view gốc, cột nội dung để thêm card).
     * [onBack] khác null thì thanh tiêu đề có nút quay lại.
     */
    fun screen(title: String, subtitle: String, onBack: (() -> Unit)? = null): Pair<View, LinearLayout> {
        val toolbar = MaterialToolbar(activity).apply {
            this.title = title
            this.subtitle = subtitle
            setBackgroundColor(PRIMARY)
            setTitleTextColor(Color.WHITE)
            setSubtitleTextColor(0xCCFFFFFF.toInt())
            if (onBack != null) {
                setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
                navigationIcon?.setTint(Color.WHITE)
                setNavigationOnClickListener { onBack() }
            }
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        val scroll = ScrollView(activity).apply {
            clipToPadding = false
            addView(content)
        }
        // Thanh tiêu đề nằm trong một khung màu; khung này lùi xuống dưới thanh trạng thái (toolbar giữ chiều cao chuẩn).
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PRIMARY)
            addView(toolbar, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BACKGROUND)
            addView(header, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
        // targetSdk 35+: app vẽ tràn viền. Thanh tiêu đề lùi xuống dưới thanh trạng thái, nội dung chừa thanh điều hướng.
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            header.setPadding(bars.left, bars.top, bars.right, dp(4))
            scroll.setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = true
        }
        return root to content
    }

    /** Card trắng bo góc, có tiêu đề và mô tả (tùy chọn). Trả về cột bên trong card. */
    fun card(parent: LinearLayout, title: String? = null, subtitle: String? = null): LinearLayout {
        val inner = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        val card = MaterialCardView(activity).apply {
            radius = dp(16).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            strokeColor = STROKE
            setCardBackgroundColor(Color.WHITE)
            addView(inner)
        }
        parent.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })
        if (title != null) {
            inner.addView(text(title, 17f, TEXT, bold = true))
        }
        if (subtitle != null) {
            inner.addView(text(subtitle, 13f, TEXT_SOFT).apply { setPadding(0, dp(4), 0, dp(4)) })
        }
        return inner
    }

    /** Card nền xanh nhạt cho ghi chú / hướng dẫn. */
    fun noteCard(parent: LinearLayout, title: String, body: CharSequence) {
        val inner = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        inner.addView(text(title, 15f, PRIMARY_DARK, bold = true))
        inner.addView(text(body, 13.5f, TEXT).apply {
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        val card = MaterialCardView(activity).apply {
            radius = dp(16).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(NOTE_BG)
            addView(inner)
        }
        parent.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })
    }

    /** Các dòng "nhãn: giá trị" (giá trị chữ đơn cách, chọn / sao chép được). Trả về các TextView giá trị để cập nhật. */
    fun infoRows(card: LinearLayout, labels: List<String>): List<TextView> = labels.map { label ->
        val value = text("", 13f, TEXT).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(5), 0, dp(5))
            addView(text(label, 13f, TEXT_SOFT), LinearLayout.LayoutParams(dp(84), WRAP))
            addView(value, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        card.addView(row)
        value
    }

    /**
     * Một chức năng trong card: tên + nhãn kiểu gửi, lệnh SDK được gọi (khung chữ đơn cách), giải thích, nút bấm.
     * Các chức năng trong cùng card cách nhau bằng một đường kẻ.
     */
    fun action(
        card: LinearLayout,
        title: String,
        event: String?,
        send: Send,
        code: String,
        explain: String,
        button: String,
        onClick: () -> Unit,
    ) {
        if (!cardsWithAction.add(card)) {
            card.addView(View(activity).apply { setBackgroundColor(STROKE) },
                LinearLayout.LayoutParams(MATCH, dp(1)).apply { topMargin = dp(4); bottomMargin = dp(12) })
        } else {
            card.addView(View(activity), LinearLayout.LayoutParams(MATCH, dp(8)))
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(text(title, 15f, TEXT, bold = true), LinearLayout.LayoutParams(0, WRAP, 1f))
            if (event != null) addView(chip(event, 0xFFF1F3F8.toInt(), TEXT_SOFT, mono = true),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) })
            addView(chip(send.label, send.bg, send.fg))
        }
        card.addView(header)
        card.addView(text(code, 12f, CODE_FG).apply {
            typeface = Typeface.MONOSPACE
            background = rounded(CODE_BG, dp(8))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setTextIsSelectable(true)
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        card.addView(text(explain, 13f, TEXT_SOFT).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        button(card, button, onClick)
    }

    /** Nút nền xanh nhạt, rộng hết card. */
    fun button(card: LinearLayout, label: String, onClick: () -> Unit) {
        card.addView(MaterialButton(activity).apply {
            text = label
            isAllCaps = false
            cornerRadius = dp(12)
            backgroundTintList = ColorStateList.valueOf(BUTTON_BG)
            setTextColor(PRIMARY_DARK)
            elevation = 0f
            stateListAnimator = null
            setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
    }

    /** Khung log nền tối: tiêu đề, nút Sao chép / Xóa, các dòng log tô màu theo loại. Trả về TextView chứa log. */
    fun logCard(parent: LinearLayout, hint: String, onCopy: () -> Unit, onClear: () -> Unit): TextView {
        val inner = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(text("Log SDK", 16f, Color.WHITE, bold = true), LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(textButton("Sao chép", onCopy))
            addView(textButton("Xóa", onClear))
        }
        inner.addView(header)
        inner.addView(text(hint, 12f, 0xFF9AA0AE.toInt()).apply { setPadding(0, dp(2), 0, dp(10)) })
        val log = text("", 12f, LOG_TEXT).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        inner.addView(log)
        val card = MaterialCardView(activity).apply {
            radius = dp(16).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(LOG_BG)
            addView(inner)
        }
        parent.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })
        return log
    }

    /** Tô màu từng dòng log: EVENT xanh dương, BATCH vàng, RESPONSE 200 xanh lá / lỗi đỏ, dòng khác xám. */
    fun renderLog(view: TextView, lines: List<String>) {
        if (lines.isEmpty()) {
            view.text = "Chưa có log. Bấm một nút ở trên."
            view.setTextColor(0xFF9AA0AE.toInt())
            return
        }
        view.setTextColor(LOG_TEXT)
        val out = SpannableStringBuilder()
        lines.forEachIndexed { i, line ->
            if (i > 0) out.append('\n')
            val color = when {
                line.startsWith("EVENT") -> 0xFF8AB4F8.toInt()
                line.startsWith("BATCH") -> 0xFFF6C26B.toInt()
                Regex("^RESPONSE HTTP 2\\d\\d").containsMatchIn(line) -> 0xFF81C995.toInt()
                line.startsWith("RESPONSE") -> 0xFFF28B82.toInt()
                else -> 0xFFC3C7D0.toInt()
            }
            val start = out.length
            out.append(line)
            out.setSpan(ForegroundColorSpan(color), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        view.text = out
    }

    fun text(value: CharSequence, size: Float, color: Int, bold: Boolean = false): TextView = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun chip(value: String, bg: Int, fg: Int, mono: Boolean = false): TextView =
        text(value, 11.5f, fg, bold = !mono).apply {
            if (mono) typeface = Typeface.MONOSPACE
            background = rounded(bg, dp(10))
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }

    private fun textButton(label: String, onClick: () -> Unit): TextView =
        text(label, 13f, 0xFF9FB4FF.toInt(), bold = true).apply {
            setPadding(dp(10), dp(6), dp(4), dp(6))
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        const val PRIMARY = 0xFF3557D6.toInt()
        const val PRIMARY_DARK = 0xFF1E3A9E.toInt()
        const val BACKGROUND = 0xFFF4F6FB.toInt()
        const val STROKE = 0xFFE3E6EE.toInt()
        const val TEXT = 0xFF1C1F26.toInt()
        const val TEXT_SOFT = 0xFF5F6472.toInt()
        const val NOTE_BG = 0xFFE8EEFF.toInt()
        const val CODE_BG = 0xFFF1F3F8.toInt()
        const val CODE_FG = 0xFF2D3A8C.toInt()
        const val BUTTON_BG = 0xFFDCE4FF.toInt()
        const val LOG_BG = 0xFF1B1E27.toInt()
        const val LOG_TEXT = 0xFFE6E8EF.toInt()
    }
}
