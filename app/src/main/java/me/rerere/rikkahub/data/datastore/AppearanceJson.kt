package me.rerere.rikkahub.data.datastore

import kotlinx.serialization.json.Json

/**
 * 外观专用的一段 JSON 编解码。
 *
 * 为什么不复用 [me.rerere.rikkahub.utils.JsonInstant]：`coerceInputValues` — 这是外观唯一需要的
 * 宽容度，但它是全局开关。开在 `JsonInstant` 上会一起改掉提供商、备份、同步的行为，那些地方
 * 反过来要求「解不出来就整份失败」，不能静默换成默认值。
 *
 * 为什么需要它：外观是手改概率最高的一段 JSON（旧版本写的枚举名、被截断的备份、同步来的半截
 * 文件）。没有 `coerceInputValues` 时，一个认不出的枚举名会抛出 `SerializationException`，
 * `tolerantAppearance` 只能整份退回 [AppearanceSetting.DEFAULT] —— 也就是说
 * `"designLanguage":"glassmorphism_v2"` 这一处坏掉，用户就丢掉字体、密度、震动和圆角。
 * 打开之后认不出的枚举值落到该属性自己的默认值，邻居字段原样保留。
 *
 * [explicitNulls] = false：可空字段（[AppearanceSetting.profileAppliedFor]）没值时干脆不写键，
 * 老版本读到的就是「键不存在 = 默认值」，和这次改动之前盘上的样子一致。
 */
internal val AppearanceJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
    explicitNulls = false
}
