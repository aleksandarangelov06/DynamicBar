package com.alek.dynamicbar.island

import com.alek.dynamicbar.R

/**
 * Picks an icon shaped like the actual product, going by the device's Bluetooth name. They're our
 * own drawings, not brand logos, which are trademarked.
 *
 * The first match wins, so specific names sit above general ones ("Echo Buds" before "Echo").
 * To add a device, add its name to the line with the right shape.
 */
object DeviceIcons {

    private fun names(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    private val BY_NAME = listOf(
        names("""ray-?ban|\bmeta glasses|oakley meta|(bose|echo) frames""") to R.drawable.ic_device_glasses,
        names(
            """\bcar\b|echo auto|carplay|android auto|handsfreelink|uconnect|mylink|\bford\b|\bsync\b|toyota|lexus|honda|acura|""" +
                """hyundai|\bkia\b|subaru|mazda|nissan|infiniti|chevrolet|chevy|\bgmc\b|cadillac|buick|\bjeep\b|dodge|""" +
                """tesla|\bbmw\b|\baudi\b|mercedes|\bmb bluetooth|volkswagen|\bvw\b|volvo|porsche"""
        ) to R.drawable.ic_device_car,
        names("""airpods max""") to R.drawable.ic_device_slab_headphones,
        names(
            """airpods|(galaxy )?buds ?[34]\b|nothing ear|\bear ?\(|freebuds|oneplus buds|redmi buds|soundcore (liberty|life p|[pkrv]\d)"""
        ) to R.drawable.ic_device_stem_buds,
        names(
            """buds|\bwf-|true wireless|\btws\b|jabra elite|beats fit|powerbeats|""" +
                """soundcore (space a|life (a|dot)|[ac]\d|sport|aero)"""
        ) to R.drawable.ic_device_round_buds,
        names(
            """\bwh-|quietcomfort|bose (qc|nc|700)|around-ear|beats (solo|studio)|momentum|crusher|soundcore (space|life (q|tune)|[qh]\d)|""" +
                """jbl (tune|live)|headphone"""
        ) to R.drawable.ic_headphones,
        names("""\btv\b|bravia|sound ?bar|chromecast|\bfire ?tv|\broku\b""") to R.drawable.ic_device_tv,
        names("""\becho\b|\bnest\b|google home|homepod|sonos (one|era|five|play)""") to R.drawable.ic_device_home_speaker,
        names(
            """jbl (flip|charge|clip|go|xtreme|pulse|grip)|boom\b|soundlink|\bsrs-|ult field|soundcore|emberton|willen|""" +
                """middleton|stormbox|beats pill|sonos (roam|move)"""
        ) to R.drawable.ic_device_portable_speaker,
    )

    fun of(name: String, kind: OutputKind): Int = when (kind) {
        OutputKind.Phone -> R.drawable.ic_phone
        OutputKind.Cast -> R.drawable.ic_cast
        // Wired ones report the phone's own name, not theirs.
        OutputKind.Headphones -> R.drawable.ic_headphones
        OutputKind.Bluetooth -> byName(name) ?: R.drawable.ic_headphones
        OutputKind.Speaker -> byName(name) ?: R.drawable.ic_speaker
    }

    private fun byName(name: String): Int? = BY_NAME.firstOrNull { (names, _) -> names.containsMatchIn(name) }?.second
}
