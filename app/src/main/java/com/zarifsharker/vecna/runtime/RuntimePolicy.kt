package com.zarifsharker.vecna.runtime

/** What the runtime supervisor should do after a periodic check. */
object RuntimePolicy {
    enum class Action { NONE, RESTART, KILL_HUNG, STOP_IDLE }

    fun next(processAlive: Boolean, failedHealthChecks: Int, idleMs: Long, keepWarmMs: Long): Action = when {
        !processAlive -> if (keepWarmMs > 0 && idleMs > keepWarmMs) Action.STOP_IDLE else Action.RESTART
        failedHealthChecks >= 3 -> Action.KILL_HUNG
        keepWarmMs > 0 && idleMs > keepWarmMs -> Action.STOP_IDLE
        else -> Action.NONE
    }

    /** 2 s, 4 s, 8 s ... at most a minute. */
    fun restartDelayMs(consecutiveCrashes: Int): Long = (2000L shl (consecutiveCrashes - 1).coerceIn(0, 5)).coerceAtMost(60_000L)

    /** After this many crashes in a row the runtime stays down and says why, instead of restarting forever. */
    fun giveUp(consecutiveCrashes: Int) = consecutiveCrashes >= 5
}