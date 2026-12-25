package com.alek.dynamicbar.update

/** What changed in each version, newest first. Add an entry with every release, a few plain words per change. */
object PatchNotes {
    class Version(val name: String, val changes: List<String>)

    val all = listOf(
        Version(
            "0.3.0",
            listOf(
                "Answer and hang up calls",
                "Deliveries and rides",
                "Reply, like and mark as read",
                "Swipe to skip songs",
                "Volume button",
                "Icons for popular headphones, speakers and cars",
                "Patch notes in the app",
            ),
        ),
        Version(
            "0.2.0",
            listOf(
                "Automatic updates",
                "Alarms, navigation and Bluetooth devices",
                "Notifications stack",
                "Equalizer follows the music",
                "Custom island color and Pixel icons",
                "Quick Settings tile",
            ),
        ),
        Version("0.1.0", listOf("First version")),
    )
}
