package ai.unplugged.posa

import android.content.Context
import android.content.Intent
import android.os.Bundle

/** One saved checklist or downloaded place attached to the current Ask draft. */
internal sealed class AskHandoff {
    abstract fun extras(): Bundle
    abstract fun destination(context: Context): Intent

    data class Place(val name: String, val latitude: Double, val longitude: Double, val stateCode: String?) : AskHandoff() {
        override fun extras() = Bundle().apply {
            putBoolean(MapActivity.EXTRA_DOWNLOADED, true)
            putString(MapActivity.EXTRA_STATE_CODE, stateCode)
            putString(MapActivity.EXTRA_PLACE_NAME, name)
            putDouble(MapActivity.EXTRA_LATITUDE, latitude)
            putDouble(MapActivity.EXTRA_LONGITUDE, longitude)
        }

        override fun destination(context: Context) = Intent(context, MapActivity::class.java).putExtras(extras())
    }

    data class Checklist(val id: Long, val name: String) : AskHandoff() {
        override fun extras() = Bundle().apply {
            putLong(EXTRA_TRIP_ID, id)
            putString(EXTRA_TRIP_NAME, name)
        }

        override fun destination(context: Context) = Intent(context, FieldKitActivity::class.java).putExtras(extras())
    }

    companion object {
        const val EXTRA_TRIP_ID = "ask_trip_id"
        const val EXTRA_TRIP_NAME = "ask_trip_name"

        fun from(extras: Bundle?): AskHandoff? {
            if (extras == null) return null
            val tripName = extras.getString(EXTRA_TRIP_NAME)
            val tripId = extras.getLong(EXTRA_TRIP_ID)
            if (tripId > 0 && !tripName.isNullOrBlank()) return Checklist(tripId, tripName)
            val name = extras.getString(MapActivity.EXTRA_PLACE_NAME)
            val lat = extras.getDouble(MapActivity.EXTRA_LATITUDE, Double.NaN)
            val lon = extras.getDouble(MapActivity.EXTRA_LONGITUDE, Double.NaN)
            if (!name.isNullOrBlank() && lat in -90.0..90.0 && lon in -180.0..180.0) {
                return Place(name, lat, lon, extras.getString(MapActivity.EXTRA_STATE_CODE))
            }
            return null
        }
    }
}
