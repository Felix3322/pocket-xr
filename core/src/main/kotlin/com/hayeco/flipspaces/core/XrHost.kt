package com.hayeco.flipspaces.core

/**
 * Unreleased (Woodboah on Reddit, 29 Nov 2026, Pocket XR 1.6.40 on an XREAL Aura puck: "it doesn't detect the glasses
 * and the tutorial keeps prompting me to plug them into my phone"): Pocket XR on an Android XR device itself, such as
 * the Aura's puck. There the system owns the glasses: it draws every app as a window of its own and tracks the head, so
 * Pocket XR's Space, glasses link and tour have nothing to work with (no external display, no glasses on USB). What it
 * can do there is its PC screens, each one a window the system places like any other. The app's icon opens the XR home
 * ([Home.XR_HOME]) instead of the trackpad, and the tour never opens by itself.
 */
object XrHost {
    /** Android XR's spatial API (PackageManager.FEATURE_XR_API_SPATIAL): declared by Android XR devices only. */
    const val FEATURE_SPATIAL = "android.software.xr.api.spatial"

    /** OpenXR on the system (PackageManager.FEATURE_XR_API_OPENXR): also Android XR devices only. */
    const val FEATURE_OPENXR = "android.software.xr.api.openxr"

    enum class Home { XR_HOME, TRACKPAD }

    /** Whether this is an Android XR device, from the system features it declares. */
    fun isAndroidXr(hasFeature: (String) -> Boolean): Boolean = hasFeature(FEATURE_SPATIAL) || hasFeature(FEATURE_OPENXR)

    /** What the app's icon opens: the XR home on Android XR, unless its "Phone layout" was chosen there. */
    fun home(androidXr: Boolean, phoneLayoutChosen: Boolean): Home =
        if (androidXr && !phoneLayoutChosen) Home.XR_HOME else Home.TRACKPAD

    /** Whether the tour may open by itself on the trackpad: never on Android XR, where its glasses steps cannot work. */
    fun tourMayOpenByItself(androidXr: Boolean): Boolean = !androidXr

    /** One PC screen as the XR home lists it. */
    sealed interface Slot {
        /** Paired with a computer: [name] is what it calls itself, else its address. */
        data class Ready(val name: String) : Slot

        /** An address typed but not paired yet. */
        data class Unpaired(val address: String) : Slot

        /** Nothing set up: opening it shows the computers found nearby. */
        data object Empty : Slot
    }

    fun slot(paired: Boolean, pcName: String?, address: String): Slot {
        val a = address.trim()
        val n = pcName?.trim().orEmpty()
        return when {
            paired -> Slot.Ready(n.ifEmpty { a })
            a.isNotEmpty() -> Slot.Unpaired(a)
            else -> Slot.Empty
        }
    }

    /** The PC screens "Open all" opens: every paired one, in order; the first alone when none is paired yet. */
    fun openAll(slots: List<Slot>): List<Int> {
        val ready = slots.indices.filter { slots[it] is Slot.Ready }
        return ready.ifEmpty { if (slots.isEmpty()) emptyList() else listOf(0) }
    }
}
