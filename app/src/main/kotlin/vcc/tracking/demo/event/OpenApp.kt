package vcc.tracking.demo.event

import mine.tracking.proto.EventIds
import mine.tracking.proto.ProtoEvent

/**
 * Bước 2 của tích hợp nhanh: event `app_open` (event 1). SDK tự thêm deeplink, nguồn cài, GAID, ngôn ngữ bàn phím…
 *
 * Event được lưu DB theo tên class đầy đủ: không đổi tên class / package / field sau khi phát hành.
 */
class OpenApp : ProtoEvent(EventIds.APP_OPEN)
