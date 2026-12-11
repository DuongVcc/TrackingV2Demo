package vcc.tracking.demo

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import mine.tracking.proto.TrackableScreen
import vcc.tracking.demo.event.ViewItem
import vcc.tracking.demo.ui.DemoUi

/**
 * Màn chi tiết: chỉ cần khai [TrackableScreen]. SDK tự phát `open_page` (7) khi màn hiện ra (`referer` = màn trước)
 * và `close_page` (5, `durationMs`) khi rời màn; event track trong lúc này mang `page_id` = `detail`.
 */
class DetailActivity : AppCompatActivity(), TrackableScreen {

    override val trackingPageId: String = "detail"
    override val trackingCategoryId: String = "demo"

    private val ui = DemoUi(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val itemId = intent.getStringExtra(EXTRA_ID) ?: "sp-1"

        val (root, content) = ui.screen("Chi tiết $itemId", "page_id = detail · category_id = demo") { finish() }
        ui.noteCard(
            content, "Màn này làm gì",
            "• Activity chỉ khai TrackableScreen (trackingPageId = \"detail\", trackingCategoryId = \"demo\").\n" +
                "• Lúc mở, SDK đã gửi close_page của màn chính và open_page của màn này (referer = home).\n" +
                "• Quay lại: close_page màn này (durationMs = thời gian ở màn) và open_page màn chính.",
        )
        val card = ui.card(content, "Event trong màn")
        ui.action(
            card, "Xem sản phẩm", "9999", DemoUi.Send.BATCH,
            "tracker.track(ViewItem(\"$itemId\", \"detail\"))",
            "Event track trong màn này tự mang page_id = detail và page_load_id của lần mở màn.",
            "Track view_item",
        ) {
            DemoApp.tracker.track(ViewItem(itemId, "detail"))
            Toast.makeText(this, "Đã track view_item", Toast.LENGTH_SHORT).show()
        }
        ui.button(card, "Quay lại màn chính") { finish() }
        setContentView(root)
    }

    companion object {
        private const val EXTRA_ID = "id"

        fun intent(context: Context, itemId: String): Intent =
            Intent(context, DetailActivity::class.java).putExtra(EXTRA_ID, itemId)
    }
}
