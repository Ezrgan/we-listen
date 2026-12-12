package app.welisten.localroom.transfer

import java.io.File
import java.io.InputStream

/**
 * Almacenamiento local de archivos de audio y portadas de una sala, indexados por `sha256`.
 *
 * En Android se implementa sobre `cacheDir/welisten_room/<roomId>/` con cuota y limpieza LRU.
 * En tests JVM se implementa sobre un directorio temporal o almacenamiento en memoria.
 */
interface TrackStorage {
    fun hasTrack(sha256: String): Boolean
    fun getTrackFile(sha256: String): File?
    fun saveTrack(sha256: String, input: InputStream, expectedSizeBytes: Long? = null): File

    fun hasArtwork(sha256: String): Boolean
    fun getArtworkFile(sha256: String): File?
    fun saveArtwork(sha256: String, bytes: ByteArray): File

    fun clearRoomCache()
}
