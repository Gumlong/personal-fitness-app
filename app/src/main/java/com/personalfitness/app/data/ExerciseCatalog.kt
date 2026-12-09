package com.personalfitness.app.data

import android.content.Context
import org.json.JSONArray
import java.util.Locale

internal data class CatalogExercise(
    val id: String,
    val englishName: String,
    val body: String,
    val equipment: String,
    val target: String,
    val steps: List<String>,
    val localizedName: String? = null,
) {
    val name: String get() = localizedName ?: exerciseNames[id] ?: englishName.replaceFirstChar { it.uppercase() }

    fun plannedExercise() = PlannedExercise(name = name, exerciseId = id)
}

internal fun readExerciseCatalog(context: Context): List<CatalogExercise> {
    val data = context.assets.open("exercises.zh.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
    val rows = JSONArray(data)
    return List(rows.length()) { index ->
        val row = rows.getJSONObject(index)
        val steps = row.getJSONArray("steps")
        CatalogExercise(
            id = row.getString("id"),
            englishName = row.getString("name"),
            body = row.getString("body"),
            equipment = row.getString("equipment"),
            target = row.getString("target"),
            steps = List(steps.length(), steps::getString),
            localizedName = row.getString("zhName"),
        )
    }.sortedBy { exerciseOrder[it.id] ?: Int.MAX_VALUE }
}

internal fun List<CatalogExercise>.searchCatalog(
    query: String,
    body: String? = null,
    equipment: String? = null,
    target: String? = null,
): List<CatalogExercise> {
    val terms = query.lowercase(Locale.ROOT).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return filter { item ->
        (body == null || item.body == body) &&
            (equipment == null || item.equipment == equipment) &&
            (target == null || item.target == target) &&
            (terms.isEmpty() || item.searchableBy(terms))
    }
}

private fun CatalogExercise.searchableBy(terms: List<String>): Boolean {
    val searchText = listOf(
        name,
        englishName,
        body,
        catalogBodyName(body),
        equipment,
        catalogEquipmentName(equipment),
        target,
        catalogTargetName(target),
        exerciseAliases[id].orEmpty(),
    ).joinToString(" ").lowercase(Locale.ROOT)
    return terms.all { it in searchText }
}

internal fun catalogBodyName(code: String): String = bodyNames[code] ?: code
internal fun catalogEquipmentName(code: String): String = equipmentNames[code] ?: code
internal fun catalogTargetName(code: String): String = targetNames[code] ?: code

private val bodyNames = mapOf(
    "shoulders" to "肩部",
    "chest" to "胸部",
    "back" to "背部",
    "upper arms" to "上臂",
    "lower arms" to "前臂",
    "upper legs" to "大腿",
    "lower legs" to "小腿",
    "waist" to "腰腹",
    "neck" to "颈部",
    "cardio" to "有氧",
)

private val equipmentNames = mapOf(
    "assisted" to "辅助器械",
    "band" to "弹力带",
    "barbell" to "杠铃",
    "body weight" to "自重",
    "bosu ball" to "波速球",
    "cable" to "拉力器",
    "dumbbell" to "哑铃",
    "elliptical machine" to "椭圆机",
    "ez barbell" to "曲杆杠铃",
    "hammer" to "锤",
    "kettlebell" to "壶铃",
    "leverage machine" to "固定器械",
    "medicine ball" to "药球",
    "olympic barbell" to "奥杆",
    "resistance band" to "阻力带",
    "roller" to "泡沫轴",
    "rope" to "绳",
    "skierg machine" to "滑雪训练机",
    "sled machine" to "雪橇",
    "smith machine" to "史密斯机",
    "stability ball" to "健身球",
    "stationary bike" to "健身车",
    "stepmill machine" to "登阶机",
    "tire" to "轮胎",
    "trap bar" to "六角杠铃",
    "upper body ergometer" to "上肢功率车",
    "weighted" to "负重",
    "wheel roller" to "健腹轮",
)

private val targetNames = mapOf(
    "abductors" to "髋外展肌群",
    "abs" to "腹肌",
    "adductors" to "髋内收肌群",
    "biceps" to "肱二头肌",
    "calves" to "小腿三头肌",
    "cardiovascular system" to "心肺",
    "delts" to "三角肌",
    "forearms" to "前臂肌群",
    "glutes" to "臀肌",
    "hamstrings" to "腘绳肌",
    "lats" to "背阔肌",
    "levator scapulae" to "肩胛提肌",
    "pectorals" to "胸肌",
    "quads" to "股四头肌",
    "serratus anterior" to "前锯肌",
    "spine" to "脊柱肌群",
    "traps" to "斜方肌",
    "triceps" to "肱三头肌",
    "upper back" to "上背肌群",
)

private val exerciseNames = mapOf(
    "0334" to "哑铃侧平举",
    "0405" to "坐姿哑铃推肩",
    "0602" to "器械反向飞鸟",
    "0584" to "器械侧平举",
    "0178" to "绳索侧平举",
    "0310" to "哑铃前平举",
    "0383" to "哑铃反向飞鸟",
    "0404" to "对握坐姿哑铃推肩",
    "0601" to "对握器械反向飞鸟",
    "0154" to "绳索反向飞鸟",
    "0025" to "杠铃平板卧推",
    "0047" to "杠铃上斜卧推",
    "0289" to "哑铃平板卧推",
    "0314" to "哑铃上斜卧推",
    "0577" to "器械推胸",
    "0576" to "坐姿器械推胸",
    "1299" to "上斜器械推胸",
    "0662" to "俯卧撑",
    "0748" to "史密斯卧推",
    "0198" to "高位下拉",
    "0197" to "宽杆高位下拉",
    "2330" to "全程高位下拉",
    "0652" to "正握引体向上",
    "1326" to "反握引体向上",
    "0253" to "窄距对握引体向上",
    "0861" to "坐姿拉力器划船",
    "0027" to "杠铃俯身划船",
    "0293" to "哑铃俯身划船",
    "0043" to "杠铃深蹲",
    "1760" to "哑铃高脚杯深蹲",
    "0770" to "史密斯深蹲",
    "0032" to "杠铃硬拉",
    "0300" to "哑铃硬拉",
    "0085" to "杠铃罗马尼亚硬拉",
    "1459" to "哑铃罗马尼亚硬拉",
    "0585" to "器械腿屈伸",
    "1460" to "行走弓步",
    "0031" to "杠铃弯举",
    "0294" to "哑铃二头弯举",
    "0313" to "哑铃锤式弯举",
    "0201" to "拉力器三头下压",
    "0200" to "绳索三头下压",
    "0274" to "仰卧卷腹",
    "1160" to "波比跳",
    "0798" to "健身车骑行",
    "3666" to "跑步机爬坡走",
)

private val exerciseAliases = mapOf(
    "0334" to "哑铃侧举 侧抬臂 三角肌中束",
    "0405" to "哑铃肩推 肩部推举 肩上推举 三角肌前束",
    "0584" to "侧举 三角肌中束",
    "0602" to "反向蝴蝶机 后束飞鸟 三角肌后束",
    "0178" to "拉力器侧平举 绳索侧举 三角肌中束",
    "0025" to "平板推胸 杠铃卧推 卧推杠铃",
    "0289" to "哑铃卧推 平板哑铃推胸",
    "0198" to "拉背 拉力器下拉 lat pulldown",
    "0861" to "绳索划船 坐姿划船",
    "0043" to "杠铃全蹲 后蹲",
    "1760" to "杯式深蹲 高脚杯蹲",
    "0585" to "腿伸展 腿伸屈 leg extension",
    "0662" to "伏地挺身 徒手 俯卧撑",
)

private val exerciseOrder = exerciseNames.keys.withIndex().associate { (index, id) -> id to index }
