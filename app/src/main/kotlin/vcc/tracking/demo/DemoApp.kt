package vcc.tracking.demo

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import mine.tracking.proto.DebugLogListener
import mine.tracking.proto.LogBatchConfig
import mine.tracking.proto.LogBatchTracker

/**
 * Bước 3 của tích hợp nhanh: tạo tracker **một lần** cho cả app, trong `Application.onCreate` (trước activity đầu tiên,
 * để SDK bắt được `app_open`, vòng đời foreground / background và màn hình đầu tiên).
 *
 * Khai báo class này ở `android:name` của thẻ `<application>` trong manifest.
 */
class DemoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        tracker = LogBatchTracker.create(
            this,
            LogBatchConfig.Builder(SERVICE_ID, BuildConfig.TRACKING_URL)
                // IP public cho local_ip: mặc định tắt, SDK không gọi dịch vụ bên ngoài nào. Bật bằng
                // .publicIpUrl("https://api.ipify.org") (dịch vụ bên thứ ba: thêm domain vào whitelist mạng của app).
                // Bản debug in JSON từng event / lô ra logcat (tag TrackingSDK), giống log của SDK iOS.
                .logJson(BuildConfig.DEBUG)
                // Nhận JSON event, lô và response để hiện ở khung log của demo. App thật chỉ gắn ở bản debug.
                .debugListener(if (BuildConfig.DEBUG) DemoLog.listener else null)
                .build(),
        )
        // Người dùng đã đăng nhập từ lần trước (null = khách, user_id "-1").
        tracker.setUserId(DemoPrefs.userId(this))
    }

    companion object {
        /**
         * Service id: id hàng đợi trong máy, **không** gửi lên server. Chọn một số > 0 và giữ nguyên mãi: event chờ gửi
         * trong DB gắn với số này, đổi số thì event của số cũ không được gửi nữa.
         */
        const val SERVICE_ID: Int = 9001

        lateinit var tracker: LogBatchTracker
            private set
    }
}

/** Lưu user đăng nhập của demo (app thật dùng phiên đăng nhập của mình). */
object DemoPrefs {
    private const val FILE = "tracking_demo"
    private const val KEY_USER = "user_id"

    fun userId(app: Application): String? =
        app.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_USER, null)

    fun setUserId(app: Application, userId: String?) {
        app.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY_USER, userId).apply()
    }
}

/**
 * Khung log của demo: mỗi dòng là một event SDK đã ghi nhận (EVENT), một lô dựng để gửi (BATCH) hoặc response của
 * server (RESPONSE). [DebugLogListener] được gọi ở thread nền của SDK nên chuyển về main thread trước khi hiện.
 */
object DemoLog {
    private const val MAX_LINES = 60
    private val main = Handler(Looper.getMainLooper())
    private val lines = ArrayDeque<String>()
    private var onChange: (() -> Unit)? = null

    /** Số response server đã nhận (đọc trên main thread); [MainActivity] dùng để chờ lô cuối trước khi khởi động lại. */
    var responses: Int = 0
        private set

    val listener: DebugLogListener = DebugLogListener { kind, eventId, json ->
        Log.d("TrackingDemo", "$kind $eventId\n$json")
        val line = when (kind) {
            DebugLogListener.Kind.EVENT -> "EVENT ${eventName(eventId)} ($eventId)"
            DebugLogListener.Kind.BATCH -> "BATCH ${Regex("\"event_id\"").findAll(json).count()} event"
            DebugLogListener.Kind.RESPONSE -> "RESPONSE HTTP $eventId"
        }
        main.post {
            if (kind == DebugLogListener.Kind.RESPONSE) responses++
            add(line)
        }
    }

    fun add(line: String) {
        lines.addFirst(line)
        while (lines.size > MAX_LINES) lines.removeLast()
        onChange?.invoke()
    }

    fun text(): String = lines.joinToString("\n")

    fun lines(): List<String> = lines.toList()

    fun clear() {
        lines.clear()
        onChange?.invoke()
    }

    fun observe(callback: (() -> Unit)?) {
        onChange = callback
    }

    private fun eventName(id: Int): String = when (id) {
        1 -> "app_open"
        5 -> "close_page"
        7 -> "open_page"
        10 -> "app_close"
        11 -> "app_pause"
        12 -> "resume_app"
        19 -> "app_update"
        20 -> "permission_result"
        2007 -> "click"
        2008 -> "notify_receive"
        2009 -> "notify_click"
        3003 -> "login_cancel"
        3004 -> "login_success"
        3005 -> "logout"
        vcc.tracking.demo.event.ViewItem.EVENT_ID -> "view_item"
        else -> "event"
    }
}
