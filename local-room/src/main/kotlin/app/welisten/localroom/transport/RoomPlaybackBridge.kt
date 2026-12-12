package app.welisten.localroom.transport

import java.io.File

/**
 * Puente mínimo entre el planificador de sala local y el reproductor de audio del dispositivo.
 *
 * En Android delega sobre `PlayerController` (Media3 / ExoPlayer).
 * En tests JVM se sustituye por un doble de test para verificar arranques y correcciones de deriva.
 */
interface RoomPlaybackBridge {
    fun prepareLocalTrack(file: File, positionMs: Long)
    fun startPlayback()
    fun pausePlayback(positionMs: Long)
    fun seekTo(positionMs: Long)
    fun setPlaybackSpeed(speed: Float)
    fun currentPositionMs(): Long
    fun isPlaying(): Boolean
}
