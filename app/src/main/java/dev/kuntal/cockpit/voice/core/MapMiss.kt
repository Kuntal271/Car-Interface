package dev.kuntal.cockpit.voice.core

/**
 * Why the cockpit's own map did not take a trip, so what she says is true: "I couldn't find" only after a real search (offline or
 * with no position nothing was looked up), and "Google Maps is taking you" only when it really opened ([says]'s failed is null).
 */
enum class MapMiss {
    NotFound, Offline, NoPosition,
    /** The place was found, but no route to it could be worked out (the router down while online): not "I couldn't find it". */
    NoRoute,
    /** "Take me home" with no Home saved on our map (nor Work): nothing searched, and she says where to save it (SavedPlaceTalk). */
    NotSaved;

    companion object {
        /** [failed]: what went wrong handing the trip to Google Maps, or null when it opened. */
        fun says(r: Replies, why: MapMiss, place: String, failed: String?): String = when (why) {
            NotFound -> if (failed == null) r.notOnMap(place) else r.notFoundNoRoute(place, failed)
            Offline -> if (failed == null) r.offlineToGoogle(place) else r.offlineNoRoute(place)
            NoPosition -> if (failed == null) r.noPositionToGoogle(place) else r.noPositionNoRoute(place)
            NoRoute -> if (failed == null) r.noRouteToGoogle(place) else r.noRouteNoGoogle(place, failed)
            NotSaved -> SavedPlaceTalk.notSaved(r.lang, place, failed)
        }
    }
}
