package com.colatracker.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.colatracker.AppConfig
import com.colatracker.data.models.Child
import com.colatracker.ui.theme.ProgressGreen
import com.colatracker.ui.theme.ProgressRed
import com.colatracker.ui.theme.ProgressYellow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Полный URL фотографии ребёнка.
 *
 * [version] ломает кэш Coil: бэкенд хранит фото под постоянным именем
 * (`photos/child_1.jpg`), поэтому без версии после перезагрузки фото
 * показывалась бы старая картинка из кэша.
 */
object PhotoVersions {
    private val _versions = MutableStateFlow<Map<Int, Long>>(emptyMap())

    /** Версии фото по id ребёнка: все экраны (список, детали, настройки) читают одну карту. */
    val versions: StateFlow<Map<Int, Long>> = _versions.asStateFlow()

    fun of(childId: Int): Long = _versions.value[childId] ?: 0L

    /** Фото перезалито — новая версия, чтобы Coil не показывал старую картинку из кэша. */
    fun bump(childId: Int, version: Long = System.currentTimeMillis()) {
        _versions.update { it + (childId to version) }
    }
}

fun childPhotoUrl(photoUrl: String?, version: Long = 0L): String? {
    if (photoUrl.isNullOrBlank()) return null
    val url = "${AppConfig.BASE_URL}/${photoUrl.trimStart('/')}"
    return if (version > 0L) "$url?v=$version" else url
}

/**
 * Цвет расхода за текущий месяц.
 *
 * Считается от `consumed / monthly_limit`, а НЕ от `remaining / monthly_limit`:
 * `remaining` — это накопительный баланс, он может быть больше месячного
 * начисления, из-за чего старая формула держала индикатор вечно зелёным.
 */
@Composable
fun monthUsageColor(child: Child): Color = monthUsageColor(child.monthUsageRatio)

@Composable
fun monthUsageColor(usageRatio: Float): Color = when {
    usageRatio <= 0.5f -> ProgressGreen
    usageRatio <= 0.8f -> ProgressYellow
    else -> ProgressRed
}

/**
 * Цвет накопленного баланса («кола-метра»).
 * Тревожно только если баланса меньше месячного начисления или он ушёл в минус.
 */
@Composable
fun balanceColor(child: Child): Color = when {
    child.isOverdrawn -> ProgressRed
    child.balanceInMonths >= 1f -> ProgressGreen
    child.balanceInMonths >= 0.3f -> ProgressYellow
    else -> ProgressRed
}

/**
 * Нужно ли показать предупреждение по ребёнку.
 */
fun needsAttention(child: Child): Boolean =
    child.isOverdrawn || child.monthUsageRatio > 0.8f

/**
 * Форматирование объёма: "750 мл" / "1.5 л".
 * Locale.ROOT — чтобы разделитель и цифры не зависели от локали устройства.
 */
fun formatVolume(ml: Int): String {
    val abs = kotlin.math.abs(ml)
    return if (abs >= 1000) {
        String.format(Locale.ROOT, "%.1f л", ml / 1000f)
    } else {
        "$ml мл"
    }
}

/**
 * Подпись «когда обновлено»: «Обновлено в 12:05» сегодня, «Обновлено 05.10 в 12:05» раньше.
 * [now] передаётся снаружи, чтобы функцию можно было проверить тестом.
 */
fun formatLastUpdated(updated: LocalDateTime, now: LocalDateTime): String {
    val time = updated.format(UPDATED_TIME)
    return if (updated.toLocalDate() == now.toLocalDate()) {
        "Обновлено в $time"
    } else {
        "Обновлено ${updated.format(UPDATED_DAY)} в $time"
    }
}

private val UPDATED_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val UPDATED_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM", Locale.ROOT)

/**
 * Человеческое описание накопленного баланса в месяцах: "хватит на ~2.4 мес."
 */
fun formatBalanceInMonths(child: Child): String? {
    if (child.monthlyLimit <= 0 || child.remaining <= 0) return null
    return String.format(Locale.ROOT, "хватит примерно на %.1f мес.", child.balanceInMonths)
}
