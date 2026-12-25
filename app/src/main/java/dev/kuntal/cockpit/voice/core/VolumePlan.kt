package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.ShellNav

/**
 * Volume, said honestly: the new number on the unit's own scale (what the volume bar shows), and "already at full volume" when a
 * "louder" would move nothing. "Louder." at the top used to change nothing and say it had. The step is worked out exactly as the
 * host applies it ([ShellNav.stepped]), so what she says is what the bar shows.
 */
object VolumePlan {
    fun plan(cmd: MegCommand.Volume, ctx: PlanContext, r: Replies): Outcome {
        if (cmd.level != null) {
            val v = MegCommand.Volume.onScale(cmd.level, ctx.volumeMax)
            return Outcome.Done(listOf(Effect.SetVolume(v)), if (v == 0) r.muted() else r.volume(v))
        }
        if (ctx.volumeMuted && cmd.step < 0) return Outcome.Say(r.alreadyMin())       // muted is as low as it goes; it stays muted
        val now = ctx.volumeLevel ?: return Outcome.Done(listOf(Effect.StepVolume(cmd.step)), if (cmd.step > 0) r.louder() else r.quieter())
        val next = ShellNav.stepped(now, cmd.step, ctx.volumeMax)
        return when {
            next == now -> Outcome.Say(if (cmd.step > 0) r.alreadyMax() else r.alreadyMin())
            next == 0 -> Outcome.Done(listOf(Effect.StepVolume(cmd.step)), r.muted())
            else -> Outcome.Done(listOf(Effect.StepVolume(cmd.step)), r.volume(next))
        }
    }
}
