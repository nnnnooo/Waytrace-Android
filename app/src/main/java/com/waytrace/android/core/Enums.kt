package com.waytrace.android.core

/** 出行方式，rawValue 与 iOS `MovementMode` 完全一致 */
enum class MovementMode(val raw: String, val title: String, val emoji: String, val argb: Int) {
    WALKING("walking", "步行", "🚶", 0xFF34C759.toInt()),
    RUNNING("running", "跑步", "🏃", 0xFFFF9500.toInt()),
    CYCLING("cycling", "骑行", "🚴", 0xFF30B0C7.toInt()),
    AUTOMOTIVE("automotive", "乘车", "🚗", 0xFF007AFF.toInt()),
    SUBWAY("subway", "地铁", "🚇", 0xFF5856D6.toInt()),
    FLYING("flying", "飞行", "✈️", 0xFFAF52DE.toInt()),
    UNKNOWN("unknown", "移动", "•", 0xFF8E8E93.toInt());

    companion object {
        fun of(raw: String?): MovementMode = entries.firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/** 心情，rawValue 与 iOS `StayMood` 一致 */
enum class StayMood(val raw: String, val title: String, val emoji: String) {
    PARTY("party", "超开心", "🥳"),
    ECSTATIC("ecstatic", "大笑", "😆"),
    HAPPY("happy", "愉快", "😄"),
    NEUTRAL("neutral", "平淡", "😐"),
    SAD("sad", "难过", "😢"),
    FRUSTRATED("frustrated", "崩溃", "😫"),
    ANGRY("angry", "生气", "😡");

    companion object {
        fun of(raw: String?): StayMood? = entries.firstOrNull { it.raw == raw }
    }
}

/**
 * 地点类型。raw 列里既可能是本表的值，也可能是 iOS 写入的 MKPOICategory* 字符串，
 * 因此读取时统一走 [of] 做映射（与 iOS `PlaceCategory.mapped` 等价）。
 */
enum class PlaceType(val raw: String, val title: String, val emoji: String) {
    HOME("home", "家", "🏠"),
    WORK("work", "公司", "💼"),
    SCHOOL("school", "学校", "🎓"),
    RESTAURANT("restaurant", "餐饮", "🍜"),
    CAFE("cafe", "咖啡", "☕"),
    MALL("mall", "商场", "🛍"),
    HOTEL("hotel", "酒店", "🏨"),
    SIGHT("sight", "景点", "📍"),
    SUPERMARKET("supermarket", "超市", "🛒"),
    HAIR_SALON("hair_salon", "理发", "💈"),
    CAR_SERVICE("car_service", "汽修", "🔧"),
    EXPRESS("express", "快递", "📦"),
    WELLNESS("wellness", "美容足浴", "💆"),
    ENTERTAINMENT("entertainment", "娱乐", "🎮"),
    OTHER("other", "其他", "📌");

    companion object {
        /** 第一层菜单默认展示的顺序 */
        val pinnedDefault = listOf(HOME, WORK, SCHOOL, RESTAURANT, CAFE, MALL, HOTEL, SIGHT)

        fun of(raw: String?): PlaceType {
            if (raw.isNullOrEmpty()) return OTHER
            directOf(raw)?.let { return it }
            return when (raw) {
                "MKPOICategorySchool", "MKPOICategoryUniversity" -> SCHOOL
                "MKPOICategoryStore" -> MALL
                "MKPOICategoryRestaurant", "MKPOICategoryBakery", "MKPOICategoryFoodMarket",
                "MKPOICategoryBrewery", "MKPOICategoryWinery", "MKPOICategoryDistillery" -> RESTAURANT
                "MKPOICategoryCafe" -> CAFE
                "MKPOICategoryNightlife" -> ENTERTAINMENT
                "MKPOICategoryLandmark", "MKPOICategoryNationalMonument", "MKPOICategoryCastle",
                "MKPOICategoryFortress", "MKPOICategoryScenicView", "MKPOICategoryMuseum",
                "MKPOICategoryLibrary", "MKPOICategoryPark", "MKPOICategoryAmusementPark",
                "MKPOICategoryZoo", "MKPOICategoryAquarium", "MKPOICategoryNationalPark",
                "MKPOICategoryBeach", "MKPOICategoryCampground" -> SIGHT
                "MKPOICategoryTheater", "MKPOICategoryMovieTheater", "MKPOICategoryStadium",
                "MKPOICategoryFitnessCenter" -> ENTERTAINMENT
                "MKPOICategoryPublicTransport", "MKPOICategoryParking", "MKPOICategoryGasStation",
                "MKPOICategoryMarina", "MKPOICategoryCarRental", "MKPOICategoryEVCharger" -> CAR_SERVICE
                "MKPOICategoryAirport" -> SIGHT
                "MKPOICategoryHotel" -> HOTEL
                "MKPOICategoryHospital", "MKPOICategoryPharmacy" -> OTHER
                else -> OTHER
            }
        }

        private fun directOf(raw: String): PlaceType? = entries.firstOrNull { it.raw == raw }
    }
}

/** 与 iOS `TagState` 同值 */
object TagState {
    const val PENDING = 0
    const val TAGGED = 1
    const val FAILED = 2
}

/** 定位精度档位，key 与 iOS `Precision.rawValue` 一致，方便日后同步偏好 */
enum class TrackingMode(val key: String, val title: String, val subtitle: String) {
    BATTERY(
        "battery", "省电",
        "低频粗定位，主打记录停留，几乎不耗电"
    ),
    BALANCED(
        "balanced", "均衡",
        "移动时自适应精度（5m/20m/50m 过滤），静止 4 分钟后自动降频休眠"
    ),
    PRECISE(
        "precise", "精细",
        "5 米过滤高精度连续定位，路线最贴合街道，适合徒步与骑行"
    );

    companion object {
        fun of(key: String?): TrackingMode = entries.firstOrNull { it.key == key } ?: BALANCED
    }
}

/** 旅程活动类型，raw 与 iOS `ActivityType` 一致 */
enum class ActivityType(val raw: String, val title: String, val emoji: String, val movement: MovementMode) {
    HIKING("hiking", "徒步", "🥾", MovementMode.WALKING),
    WALKING("walking", "步行", "🚶", MovementMode.WALKING),
    RUNNING("running", "跑步", "🏃", MovementMode.RUNNING),
    CYCLING("cycling", "骑行", "🚴", MovementMode.CYCLING);

    companion object {
        fun of(raw: String?): ActivityType? = entries.firstOrNull { it.raw == raw }

        val recordable = listOf(HIKING, WALKING, RUNNING, CYCLING)
    }
}

/** 记录状态 */
enum class TrackActivity(val title: String) {
    OFF("未开启自动记录"),
    STARTING("正在获取定位…"),
    MOVING("正在记录轨迹"),
    STATIONARY("静止休眠中"),
    PAUSED("已暂停记录")
}
