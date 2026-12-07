package com.personalfitness.app.timer

data class WorkoutTimer(
    val accumulatedMillis: Long = 0L,
    val startedAtMillis: Long? = null,
) {
    val isRunning: Boolean
        get() = startedAtMillis != null

    fun start(nowMillis: Long): WorkoutTimer =
        if (isRunning) this else copy(startedAtMillis = nowMillis)

    fun pause(nowMillis: Long): WorkoutTimer =
        if (isRunning) WorkoutTimer(accumulatedMillis = elapsedMillis(nowMillis)) else this

    fun elapsedMillis(nowMillis: Long): Long {
        val start = startedAtMillis ?: return accumulatedMillis
        if (nowMillis < start) return accumulatedMillis
        return accumulatedMillis + (nowMillis - start)
    }

    fun elapsedSeconds(nowMillis: Long): Long = elapsedMillis(nowMillis) / 1_000
}

fun stopwatchText(seconds: Long): String {
    val hours = seconds / 3_600
    val minutes = (seconds / 60 % 60).toString().padStart(2, '0')
    val remainder = (seconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "${hours.toString().padStart(2, '0')}:$minutes:$remainder" else "$minutes:$remainder"
}
