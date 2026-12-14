package vcc.tracking.demo

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import mine.tracking.proto.Click
import mine.tracking.proto.InstallLink
import mine.tracking.proto.InstallReferrer
import mine.tracking.proto.LoginCancel
import mine.tracking.proto.LoginSuccess
import mine.tracking.proto.Logout
import mine.tracking.proto.NotifyClick
import mine.tracking.proto.NotifyReceive
import mine.tracking.proto.PermissionResult
import mine.tracking.proto.TrackableScreen
import vcc.tracking.demo.event.OpenApp
import vcc.tracking.demo.event.ViewItem
import vcc.tracking.demo.ui.DemoUi

/**
 * Màn chính của demo: activity mở bằng launcher **và** nhận link (`singleTop`).
 *
 * - Bước 4 của tích hợp nhanh: `trackAppOpen` ở [onCreate], `onDeeplink` ở [onNewIntent].
 * - [TrackableScreen]: SDK tự phát `open_page` / `close_page` với `page_id` = `home` (không khai thì dùng tên class).
 * - Mỗi nút gọi một chức năng của SDK; khung log ở cuối màn hiện các event SDK ghi nhận và response của server.
 */
class MainActivity : AppCompatActivity(), TrackableScreen {

    override val trackingPageId: String = "home"

    private val tracker get() = DemoApp.tracker
    private val ui = DemoUi(this)
    private lateinit var info: List<TextView>
    private lateinit var log: TextView

    /** Xin quyền thông báo (Android 13+) → event chuẩn `permission_result` (20). */
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            tracker.track(PermissionResult("notification", if (granted) "granted" else "denied", "demo_button"))
            toast(if (granted) "Đã cho phép thông báo" else "Đã từ chối thông báo")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())

        // Bước 4: app_open (gửi ngay, kèm deeplink nếu app được mở bằng link). Mỗi lần khởi động SDK chỉ gửi một
        // app_open. Link chỉ lấy ở lần tạo đầu tiên: activity tạo lại (xoay màn hình, khôi phục sau khi process bị
        // dừng) không gửi lại link cũ thành resume_app.
        trackNotificationClick(intent)
        tracker.trackAppOpen(OpenApp(), if (savedInstanceState == null) appLink(intent?.data) else null)
        if (savedInstanceState == null) {
            route(intent?.data)
            // Deeplink hoãn: link người dùng bấm trước khi cài app (qua CH Play). Trả một lần mỗi lượt cài, trong 24 giờ.
            tracker.fetchDeferredDeeplink { link ->
                if (link != null) {
                    DemoLog.add("Deeplink hoãn: ${link.url.ifEmpty { link.target }} (click_id=${link.clickId})")
                    route(link.uri()) // SDK không tự điều hướng: app tự mở màn tương ứng.
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Link mở khi app đang chạy / ở nền → resume_app kèm deeplink, gửi ngay.
        trackNotificationClick(intent)
        appLink(intent.data)?.let { tracker.onDeeplink(it) }
        route(intent.data)
    }

    override fun onResume() {
        super.onResume()
        DemoLog.observe { ui.renderLog(log, DemoLog.lines()) }
        ui.renderLog(log, DemoLog.lines())
        showInfo()
    }

    override fun onPause() {
        DemoLog.observe(null)
        super.onPause()
    }

    // ---- Các chức năng (mỗi hàm là một nút) ----

    /** Event riêng của app, gửi theo lô (mỗi 30 giây hoặc khi đủ 50 event). */
    private fun trackCustomEvent() {
        tracker.track(ViewItem("sp-1", "home"))
        toast("Đã track view_item (gửi theo lô)")
    }

    /** Event quan trọng cần lên server ngay. */
    private fun trackForceEvent() {
        tracker.track(ViewItem("sp-2", "push"), force = true)
        toast("Đã track view_item, gửi ngay")
    }

    /** Event chuẩn `click` (2007). */
    private fun trackClick() {
        tracker.track(Click("buy_button", value = "sp-1", status = "success", position = 1))
        toast("Đã track click")
    }

    /** Đăng nhập thành công (3004): SDK gửi hết event của user cũ, đổi user, gửi ngay. */
    private fun login() {
        val userId = "demo-user-1"
        tracker.loginSuccess(userId, LoginSuccess(authMethod = "phone", isNewUser = false).hashPhone("0912 345 678"))
        DemoPrefs.setUserId(application, userId)
        showInfo()
        toast("Đăng nhập: $userId")
    }

    /** Thoát màn đăng nhập giữa chừng (3003). */
    private fun loginCancel() {
        tracker.track(LoginCancel("google"))
        toast("Đã track login_cancel")
    }

    /** Đăng xuất (3005): gửi ngay với user hiện tại, rồi về khách (user_id "-1"). */
    private fun logout() {
        tracker.logout(Logout("user_action"))
        DemoPrefs.setUserId(application, null)
        showInfo()
        toast("Đã đăng xuất")
    }

    /** Màn không phải Activity (tab, Fragment): báo SDK màn đang hiện → close_page màn cũ + open_page màn mới. */
    private fun switchTab(tabName: String) {
        tracker.setPage("home", tabName = tabName)
        toast("Tab $tabName")
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            toast("Android < 13 không cần xin quyền thông báo")
        }
    }

    /**
     * Thông báo thử: lúc nhận → `notify_receive` (2008, SDK tự điền `appState`); người dùng bấm → `notify_click` (2009)
     * ([trackNotificationClick]) và mở app bằng deeplink trong thông báo.
     */
    private fun postNotification() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            toast("Bấm \"Xin quyền thông báo\" trước")
            return
        }
        val manager = NotificationManagerCompat.from(this)
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Demo", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val deeplink = "trackingbasic://detail?id=sp-3&click_id=notify-1"
        val open = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse(deeplink))
            .putExtra(EXTRA_FROM_NOTIFICATION, true)
        val pending = PendingIntent.getActivity(
            this, 1, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Sản phẩm mới")
            .setContentText("Bấm để mở sp-3")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(1, notification)
        // App thật gọi ở chỗ nhận push (vd FirebaseMessagingService.onMessageReceived).
        tracker.track(NotifyReceive(type = "promo", notifyType = "local", subType = "new_item", ownerId = "sp-3"))
        toast("Đã gửi thông báo, kéo thanh thông báo xuống để bấm")
    }

    private fun trackNotificationClick(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false) != true) return
        intent.removeExtra(EXTRA_FROM_NOTIFICATION)
        tracker.track(
            NotifyClick(type = "promo", notifyType = "local", subType = "new_item", ownerId = "sp-3",
                deeplinkUrl = intent.dataString),
        )
    }

    /** Nguồn cài từ CH Play: cùng dữ liệu với extra của `app_open`. SDK không hiện giao diện. */
    private fun showInstallReferrer() {
        tracker.fetchInstallReferrer { ref ->
            AlertDialog.Builder(this)
                .setTitle("Nguồn cài (${ref.status})")
                .setMessage(
                    "referrer: ${ref.referrer.ifEmpty { "(rỗng)" }}\n" +
                        "click id: ${ref.clickId.ifEmpty { "(rỗng)" }}\n" +
                        "giả lập: ${ref.isSimulated}\n" +
                        "cờ admdebug=trace: ${ref.isDebugTrace}",
                )
                .setPositiveButton("Đóng", null)
                .show()
        }
    }

    /**
     * Link cài app qua CH Play cho người chưa cài (web, QR, marketing). Sau khi cài, `app_open` có `referrerClickId` và
     * `installReferrer`, `fetchDeferredDeeplink` trả deeplink trong link.
     */
    private fun createInstallLink() {
        val link = InstallLink.Builder(packageName)
            .clickId(InstallLink.newClickId())
            .deeplink("trackingbasic://detail?id=sp-9")
            .utmSource("demo")
            .utmCampaign("install_link")
            .build()
        val dialog = AlertDialog.Builder(this)
            .setTitle("Link cài app")
            .setMessage("${link.playUrl}\n\nreferrer app nhận sau khi cài:\n${link.referrer}")
            .setPositiveButton("Sao chép") { _, _ ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("install link", link.playUrl))
                toast("Đã sao chép")
            }
            .setNegativeButton("Đóng", null)
        if (isDebuggable()) {
            // Chỉ bản debug: giả lập "đã cài từ link này" để thử app_open có nguồn cài và deeplink hoãn mà không cần
            // đưa app lên CH Play. App khởi động lại để có app_open mới.
            dialog.setNeutralButton("Giả lập cài") { _, _ ->
                InstallReferrer.simulate(this, link.referrer)
                restartApp()
            }
        }
        dialog.show()
    }

    // ---- Điều hướng, giao diện ----

    /** Mở màn theo link `trackingbasic://detail?id=…` (link mở app, thông báo, deeplink hoãn). */
    private fun route(uri: Uri?) {
        val link = appLink(uri) ?: return
        startActivity(DetailActivity.intent(this, link.getQueryParameter("id") ?: "sp-1"))
    }

    /**
     * Kiểm tra link trước khi chuyển cho SDK hoặc mở màn: bất kỳ app / trang web nào cũng gửi được link
     * `trackingbasic://…` tới app, nên chỉ nhận đúng scheme, màn và tham số app hiểu; link khác trả `null` (không gửi
     * deeplink, không mở màn). `click_id` trong link do người ngoài tự điền được: server phải đối chiếu với log click
     * trước khi tính là lượt click thật.
     */
    private fun appLink(uri: Uri?): Uri? {
        if (uri == null || uri.scheme != "trackingbasic" || !uri.isHierarchical || uri.host != "detail") return null
        val id = uri.getQueryParameter("id")
        val clickId = uri.getQueryParameter("click_id")
        if (id != null && !SAFE_VALUE.matches(id)) return null
        if (clickId != null && !SAFE_VALUE.matches(clickId)) return null
        return uri
    }

    private fun showInfo() {
        val values = listOf(
            BuildConfig.TRACKING_URL,
            DemoApp.SERVICE_ID.toString(),
            tracker.userId().let { if (it == "-1") "-1 (khách)" else it },
            tracker.sessionId(),
            tracker.devices.deviceId,
        )
        info.zip(values).forEach { (view, value) -> view.text = value }
    }

    /**
     * Gửi hàng đợi rồi khởi động lại app. Chờ server trả lời lô vừa gửi (dòng RESPONSE mới trong log) hoặc tối đa
     * [RESTART_WAIT_MS] rồi mới dừng process: dừng giữa lúc đang gửi thì lô đó không mất (vẫn nằm trong DB) nhưng có
     * thể bị gửi lại lần nữa ở lần mở sau nếu server đã nhận.
     */
    private fun restartApp() {
        val responsesBefore = DemoLog.responses
        tracker.flush()
        val restart = Intent.makeRestartActivityTask(packageManager.getLaunchIntentForPackage(packageName)!!.component)
        val handler = Handler(Looper.getMainLooper())
        val deadline = System.currentTimeMillis() + RESTART_WAIT_MS
        handler.post(object : Runnable {
            override fun run() {
                if (DemoLog.responses == responsesBefore && System.currentTimeMillis() < deadline) {
                    handler.postDelayed(this, 100)
                    return
                }
                startActivity(restart)
                Process.killProcess(Process.myPid())
            }
        })
    }

    private fun isDebuggable(): Boolean = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    /** Giao diện: mỗi chức năng = tên, lệnh SDK được gọi, giải thích, nút bấm (dựng bằng [DemoUi]). */
    private fun buildUi(): View {
        val (root, content) = ui.screen("Tracking Demo", "Tracking SDK 2.0 · tracking-proto:2.0.0")

        info = ui.infoRows(ui.card(content, "Thông tin"), listOf("Server", "Service id", "User", "Session", "Device id"))

        ui.noteCard(
            content, "Cách dùng",
            "• Mỗi nút gọi một hàm của SDK; khung xám là lệnh được gọi.\n" +
                "• Nhãn \"gửi ngay\": event lên server trong vài giây, kèm các event đang chờ. \"theo lô\": sau tối đa " +
                "30 giây hoặc khi đủ 50 event, chỉ khi app đang mở và có mạng.\n" +
                "• Kết quả xem ở khung Log SDK cuối màn: EVENT = SDK đã ghi event, BATCH = một lô được gửi, " +
                "RESPONSE = server trả về (HTTP 200 là thành công).\n" +
                "• Lúc mở app SDK đã tự gửi open_page (7, màn home) và app_open (1, 26 extra về thiết bị, nguồn cài, deeplink " +
                "và chữ ký sig để server kiểm tra; login_success cũng có sig).",
        )

        val events = ui.card(content, "Event", "Event riêng của app và event chuẩn.")
        ui.action(
            events, "Event riêng", "9999", DemoUi.Send.BATCH,
            "tracker.track(ViewItem(\"sp-1\", \"home\"))",
            "Event của app: content.item_id = sp-1, extra source = home. Chờ gửi theo lô; bấm \"Gửi hàng đợi\" " +
                "để gửi luôn.",
            "Track view_item",
        ) { trackCustomEvent() }
        ui.action(
            events, "Event gửi ngay", "9999", DemoUi.Send.NOW,
            "tracker.track(ViewItem(\"sp-2\", \"push\"),\n    force = true)",
            "Cùng event nhưng gửi ngay, kèm mọi event đang chờ. Dùng cho event quan trọng (mua hàng, mở từ push).",
            "Track view_item (force)",
        ) { trackForceEvent() }
        ui.action(
            events, "Click", "2007", DemoUi.Send.BATCH,
            "tracker.track(Click(\n    \"buy_button\", value = \"sp-1\",\n    status = \"success\", position = 1))",
            "Event chuẩn click, extra elementName / value / status / position.",
            "Track click",
        ) { trackClick() }
        ui.action(
            events, "Gửi hàng đợi", null, DemoUi.Send.NOW,
            "tracker.flush()",
            "Gửi ngay mọi event đang chờ. Hàng đợi trống thì không có BATCH.",
            "Flush",
        ) { tracker.flush(); toast("Đã flush") }

        val pages = ui.card(
            content, "Màn hình",
            "App chỉ khai page_id; SDK tự gửi open_page khi màn hiện và close_page (kèm durationMs) khi rời màn.",
        )
        ui.action(
            pages, "Mở màn chi tiết", "5 / 7", DemoUi.Send.BATCH,
            "class DetailActivity : TrackableScreen {\n    override val trackingPageId = \"detail\"\n}",
            "close_page màn home, open_page màn detail (referer = home). Quay lại thì ngược lại. Event track trong " +
                "màn đó mang page_id = detail.",
            "Mở DetailActivity",
        ) { startActivity(DetailActivity.intent(this, "sp-1")) }
        ui.action(
            pages, "Đổi tab", "5 / 7", DemoUi.Send.BATCH,
            "tracker.setPage(\"home\", tabName = \"new\")",
            "Cho màn không phải Activity (tab, Fragment, Compose): close_page màn cũ + open_page có extra tabName. " +
                "Bấm lại cùng tab thì không gửi gì.",
            "Tab Tin mới (new)",
        ) { switchTab("new") }
        ui.button(pages, "Tab Nổi bật (hot)") { switchTab("hot") }

        val account = ui.card(content, "Tài khoản", "Chỉ cần nếu app có đăng nhập. Khách có user_id = -1.")
        ui.action(
            account, "Đăng nhập", "3004", DemoUi.Send.NOW,
            "tracker.loginSuccess(\"demo-user-1\",\n    LoginSuccess(\"phone\").hashPhone(phone))",
            "Gửi hết event của user cũ, đổi user, gửi login_success. Số điện thoại chỉ gửi SHA-256 (hashedPhone). " +
                "Từ đây mọi event có user_id = demo-user-1 (xem dòng User ở trên).",
            "Đăng nhập demo-user-1",
        ) { login() }
        ui.action(
            account, "Hủy đăng nhập", "3003", DemoUi.Send.BATCH,
            "tracker.track(LoginCancel(\"google\"))",
            "Người dùng thoát màn đăng nhập giữa chừng.",
            "Track login_cancel",
        ) { loginCancel() }
        ui.action(
            account, "Đăng xuất", "3005", DemoUi.Send.NOW,
            "tracker.logout(Logout(\"user_action\"))",
            "Gửi logout ngay với user hiện tại, rồi về khách (user_id = -1).",
            "Đăng xuất",
        ) { logout() }

        val notify = ui.card(content, "Thông báo")
        ui.action(
            notify, "Xin quyền thông báo", "20", DemoUi.Send.BATCH,
            "tracker.track(PermissionResult(\n    \"notification\", status, \"demo_button\"))",
            "Xin quyền POST_NOTIFICATIONS (Android 13+); kết quả gửi permission_result với status = granted / denied.",
            "Xin quyền",
        ) { requestNotificationPermission() }
        ui.action(
            notify, "Thông báo thử", "2008 · 2009", DemoUi.Send.NOW,
            "// lúc nhận thông báo\ntracker.track(NotifyReceive(...))\n// lúc người dùng bấm\ntracker.track(NotifyClick(...))",
            "Hiện một thông báo và gửi notify_receive (SDK tự điền appState). Kéo thanh thông báo xuống rồi bấm: " +
                "notify_click + resume_app (12) có deeplinkUrl, parsedClickId = notify-1, mở màn chi tiết sp-3. " +
                "Cần cấp quyền trước.",
            "Gửi thông báo",
        ) { postNotification() }

        val install = ui.card(content, "Nguồn cài và link")
        ui.action(
            install, "Xem nguồn cài", null, DemoUi.Send.NONE,
            "tracker.fetchInstallReferrer { info ->\n    // info.status, info.referrer, ...\n}",
            "Dữ liệu CH Play trả về cho lượt cài này, giống các extra nguồn cài của app_open. Cài qua Android Studio / " +
                "adb thì referrer là organic.",
            "Xem nguồn cài",
        ) { showInstallReferrer() }
        ui.action(
            install, "Tạo link cài app", null, DemoUi.Send.NONE,
            "InstallLink.Builder(packageName)\n    .clickId(InstallLink.newClickId())\n    .deeplink(deeplink)   // màn mở sau khi cài\n    .utmSource(\"demo\")\n    .build()",
            "Link CH Play có referrer (click_id, deeplink, utm) cho người chưa cài app. Bản debug có nút \"Giả lập " +
                "cài\": app khởi động lại như vừa cài từ link, app_open có referrerStatus = SIMULATED, referrerClickId, " +
                "và deeplink hoãn tự mở màn chi tiết sp-9.",
            "Tạo link",
        ) { createInstallLink() }

        ui.noteCard(
            content, "Tự động (không cần nút)",
            "• Về Home: app_pause (11) gửi ngay. Mở lại: resume_app (12) với backgroundDurationMs = thời gian ở nền, " +
                "cùng sessionId.\n" +
                "• Tắt hẳn app rồi mở lại: app_close (10) của phiên trước, rồi app_open mới.\n" +
                "• Mở bằng link trackingbasic://detail?id=sp-5&click_id=thu-1: app đang chạy thì resume_app gửi ngay " +
                "có deeplinkUrl, parsedClickId; app đã tắt thì app_open mang deeplink. App mở màn chi tiết theo link.",
        )

        log = ui.logCard(
            content,
            "Mới nhất ở trên · JSON đầy đủ: adb logcat -s TrackingSDK TrackingDemo",
            onCopy = {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("log", DemoLog.text()))
                toast("Đã sao chép log")
            },
            onClear = { DemoLog.clear() },
        )
        return root
    }

    companion object {
        private const val CHANNEL_ID = "demo"
        private const val EXTRA_FROM_NOTIFICATION = "from_notification"
        private const val RESTART_WAIT_MS = 5_000L
        private val SAFE_VALUE = Regex("[A-Za-z0-9._-]{1,128}")
    }
}
