package vcc.tracking.demo.event

import mine.tracking.proto.ProtoEvent

/**
 * Event riêng của app: kế thừa [ProtoEvent] với `event_id` do team data cấp.
 * - Trường nội dung có sẵn của server: [content] (`itemId`, `categoryId`, `boxId`, `postId`…).
 * - Thông tin thêm: [putExtra] (map String → String, `null` gửi thành `""`).
 *
 * Không đổi tên class / package / field sau khi phát hành: event chờ gửi được đọc lại từ DB theo các tên này.
 */
class ViewItem(itemId: String, source: String) : ProtoEvent(EVENT_ID) {
    init {
        content().itemId = itemId
        putExtra("source", source)
    }

    companion object {
        /** Mã thử của demo. App thật dùng mã team data cấp. */
        const val EVENT_ID: Int = 9999
    }
}
