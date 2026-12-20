package com.aio.headunit.maps

import android.content.Context
import android.os.Environment
import androidx.core.content.ContextCompat
import java.io.File

/** The three files the PC data-prep script produces. They live together in one folder. */
data class MapFiles(val dir: File) {
    val map = File(dir, MAP_NAME)
    val route = File(dir, ROUTE_NAME)
    val places = File(dir, PLACES_NAME)

    val hasMap get() = map.isFile
    val hasRoute get() = route.isFile
    val hasPlaces get() = places.isFile

    companion object {
        const val FOLDER = "HeadUnit"
        const val MAP_NAME = "jabodetabek.map"
        const val ROUTE_NAME = "route.bin"
        const val PLACES_NAME = "places.db"
    }
}

object MapData {

    /**
     * Looks for a `HeadUnit` folder holding the map files: on every storage volume (memory card first),
     * and in the app's own per-volume folder (which needs no permission and is where `adb push` can write).
     */
    fun locate(context: Context): MapFiles? {
        val candidates = LinkedHashSet<File>()
        // App-specific dirs: /storage/XXXX-XXXX/Android/data/<pkg>/files  ->  also try the volume root.
        ContextCompat.getExternalFilesDirs(context, null).filterNotNull().forEach { appDir ->
            candidates += appDir
            val root = appDir.absolutePath.substringBefore("/Android/", "")
            if (root.isNotEmpty()) candidates += File(root, MapFiles.FOLDER)
        }
        candidates += File(Environment.getExternalStorageDirectory(), MapFiles.FOLDER)
        File("/storage").listFiles()?.forEach { candidates += File(it, MapFiles.FOLDER) }
        candidates += File("/mnt/extSdCard", MapFiles.FOLDER)
        candidates += File("/mnt/sdcard", MapFiles.FOLDER)

        return candidates.map(::MapFiles).firstOrNull { it.hasMap }
            ?: candidates.map(::MapFiles).firstOrNull { it.hasRoute }
    }

    /** Human-readable hint for the "data not found" screen. */
    const val EXPECTED = "memory card  >  HeadUnit  >  jabodetabek.map, route.bin, places.db"
}
