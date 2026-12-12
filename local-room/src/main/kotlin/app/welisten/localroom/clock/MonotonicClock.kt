package app.welisten.localroom.clock

/**
 * Fuente de tiempo monotónico en milisegundos (inmune a cambios de reloj de pared).
 *
 * En Android se implementa con `SystemClock.elapsedRealtime()`.
 * En tests JVM se reemplaza por un reloj determinista controlado.
 */
fun interface MonotonicClock {
    fun nowMs(): Long
}
