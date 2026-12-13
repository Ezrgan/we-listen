package app.welisten.localroom.clock

import app.welisten.localroom.model.ClockEstimate
import kotlin.math.abs

/** Colchón de arranque programado: el Host fija el inicio 1000 ms en el futuro. */
const val LEAD_TIME_MS: Long = 1000L

/** Zona muerta de deriva: por debajo de este valor no se toca la reproducción. */
const val DRIFT_DEADBAND_MS: Long = 35L

/** Por encima de este valor de deriva se hace un seek duro en vez de micro-ajuste. */
const val DRIFT_HARD_SEEK_MS: Long = 250L

/** Una vez ajustando velocidad, se vuelve a 1.0f al entrar por debajo de este umbral. */
const val DRIFT_RESTORE_MS: Long = 20L

/** Velocidad usada cuando el cliente va adelantado (hay que frenarlo). */
const val DRIFT_SPEED_AHEAD: Float = 0.98f

/** Velocidad usada cuando el cliente va atrasado (hay que acelerarlo). */
const val DRIFT_SPEED_BEHIND: Float = 1.02f

/** Velocidad normal de reproducción. */
const val DRIFT_SPEED_NORMAL: Float = 1.0f

/** Ráfaga inicial de pings al unirse a la sala. */
const val INITIAL_PING_BURST: Int = 6

/** Separación entre pings de la ráfaga inicial. */
const val INITIAL_PING_INTERVAL_MS: Long = 150L

/** Ping periódico durante la sesión activa. */
const val STEADY_PING_INTERVAL_MS: Long = 15_000L

/** Muestras inválidas con RTT superior o igual a este valor se descartan. */
const val MAX_VALID_RTT_MS: Long = 2_000L

/** Tamaño de la ventana deslizante de muestras válidas. */
const val CLOCK_SAMPLE_WINDOW: Int = 8

/** Número de muestras más rápidas usadas para estimar el offset. */
const val CLOCK_BEST_SAMPLES: Int = 3

/** Acción de corrección de deriva devuelta por [ClockSynchronizer.driftAction]. */
enum class DriftMode {
    NONE,
    SPEED_ADJUST,
    HARD_SEEK,
}

/**
 * Acción concreta a aplicar al reproductor local.
 *
 * `seekToPositionMs` solo se rellena en [DriftMode.HARD_SEEK].
 */
data class DriftAction(
    val mode: DriftMode,
    val playbackSpeed: Float,
    val seekToPositionMs: Long? = null,
)

/** Resultado de proyectar un arranque programado al reloj local del cliente. */
data class ScheduledStart(
    val localStartMs: Long,
    val targetPositionMs: Long,
    val startImmediately: Boolean,
    val waitMs: Long,
)

/**
 * Estimación de offset estilo NTP entre el reloj monotónico del cliente y el del Host.
 *
 * Cada muestra `(t1, t2, t3, t4)` produce:
 * - `rtt = (t4 - t1) - (t3 - t2)`
 * - `offset = ((t2 - t1) + (t3 - t4)) / 2`
 * - relación `hostTime = clientTime + offset`
 *
 * Se mantiene una ventana deslizante de las últimas [CLOCK_SAMPLE_WINDOW] muestras
 * válidas y se estima el offset como la mediana de las [CLOCK_BEST_SAMPLES] con menor RTT.
 * La instancia es segura para usarse desde el bucle de pings y desde el planificador.
 */
class ClockSynchronizer(
    private val windowSize: Int = CLOCK_SAMPLE_WINDOW,
    private val bestSampleCount: Int = CLOCK_BEST_SAMPLES,
) {
    private data class Sample(
        val rttMs: Long,
        val offsetMs: Long,
        val atLocalMs: Long,
    )

    private val samples = ArrayDeque<Sample>()
    private var currentEstimate: ClockEstimate? = null

    init {
        require(windowSize > 0) { "windowSize must be positive" }
        require(bestSampleCount in 1..windowSize) { "bestSampleCount must be within 1..windowSize" }
    }

    /** Estimación vigente o `null` si todavía no hay muestras válidas. */
    @Synchronized
    fun estimate(): ClockEstimate? = currentEstimate

    @Synchronized
    fun sampleCount(): Int = samples.size

    /**
     * Añade una muestra NTP. Devuelve la estimación resultante o la vigente si la muestra
     * se descarta por RTT negativo o mayor o igual a [MAX_VALID_RTT_MS].
     *
     * @param localNowMs instante local asociado a `t4` (por defecto `t4`).
     */
    @Synchronized
    fun addSample(
        t1: Long,
        t2: Long,
        t3: Long,
        t4: Long,
        localNowMs: Long = t4,
    ): ClockEstimate? {
        val rttMs = (t4 - t1) - (t3 - t2)
        if (rttMs < 0L || rttMs >= MAX_VALID_RTT_MS) {
            return currentEstimate
        }
        val offsetMs = ((t2 - t1) + (t3 - t4)) / 2L

        samples.addLast(Sample(rttMs = rttMs, offsetMs = offsetMs, atLocalMs = localNowMs))
        while (samples.size > windowSize) {
            samples.removeFirst()
        }

        val best = samples
            .sortedWith(compareBy<Sample> { it.rttMs }.thenBy { it.atLocalMs })
            .take(bestSampleCount)

        currentEstimate = ClockEstimate(
            offsetMs = median(best.map { it.offsetMs }),
            minRttMs = best.first().rttMs,
            sampleCount = samples.size,
            updatedAtLocalMs = localNowMs,
        )
        return currentEstimate
    }

    /** Descarta todas las muestras (por ejemplo al salir de la sala). */
    @Synchronized
    fun reset() {
        samples.clear()
        currentEstimate = null
    }

    /**
     * Convierte un instante del reloj del Host al reloj local, compensando el offset
     * Bluetooth del dispositivo (`hostTime - offset - bluetoothOffsetMs`).
     */
    fun toLocalTime(hostTimeMs: Long, bluetoothOffsetMs: Long = 0L): Long {
        val offset = requireEstimate().offsetMs
        return hostTimeMs - offset - bluetoothOffsetMs
    }

    /** Convierte un instante del reloj local al del Host (`localTime + offset`). */
    fun toHostTime(localTimeMs: Long): Long = localTimeMs + requireEstimate().offsetMs

    /**
     * Proyecta el arranque de una pista programada por el Host.
     *
     * `localStartMs = startAtHostMs - clockOffsetMs - bluetoothOffsetMs`.
     * Si ese instante ya pasó, devuelve `startImmediately = true` y la posición
     * proyectada `positionMs + (localNowMs - localStartMs)`.
     */
    fun projectStart(
        startAtHostMs: Long,
        positionMs: Long,
        localNowMs: Long,
        bluetoothOffsetMs: Long = 0L,
    ): ScheduledStart {
        val localStartMs = toLocalTime(startAtHostMs, bluetoothOffsetMs)
        val lateByMs = localNowMs - localStartMs
        return if (lateByMs >= 0L) {
            ScheduledStart(
                localStartMs = localStartMs,
                targetPositionMs = positionMs + lateByMs,
                startImmediately = true,
                waitMs = 0L,
            )
        } else {
            ScheduledStart(
                localStartMs = localStartMs,
                targetPositionMs = positionMs,
                startImmediately = false,
                waitMs = -lateByMs,
            )
        }
    }

    /**
     * Posición esperada en el reproductor local a partir del último `SYNC_HEARTBEAT`:
     * `positionMs + ((localNowMs + clockOffsetMs + bluetoothOffsetMs) - hostNowMs)`.
     */
    fun expectedPositionMs(
        positionMs: Long,
        hostNowMs: Long,
        localNowMs: Long,
        bluetoothOffsetMs: Long = 0L,
    ): Long {
        val offset = requireEstimate().offsetMs
        return positionMs + ((localNowMs + offset + bluetoothOffsetMs) - hostNowMs)
    }

    /**
     * Calcula la corrección de deriva comparando la posición real con la esperada.
     *
     * - `|drift| <= 35 ms` → [DriftMode.NONE] (zona muerta).
     * - `35 < |drift| <= 250 ms` → [DriftMode.SPEED_ADJUST] (0.98f si va adelantado,
     *   1.02f si va atrasado) y vuelve a 1.0f al entrar en `< 20 ms`.
     * - `|drift| > 250 ms` → [DriftMode.HARD_SEEK] a la posición esperada.
     *
     * @param currentSpeed velocidad actual del reproductor, para decidir si hay que restaurar 1.0f.
     */
    fun driftAction(
        actualPositionMs: Long,
        expectedPositionMs: Long,
        currentSpeed: Float = DRIFT_SPEED_NORMAL,
    ): DriftAction {
        val driftMs = actualPositionMs - expectedPositionMs
        val magnitude = abs(driftMs)
        return when {
            magnitude > DRIFT_HARD_SEEK_MS -> DriftAction(
                mode = DriftMode.HARD_SEEK,
                playbackSpeed = DRIFT_SPEED_NORMAL,
                seekToPositionMs = expectedPositionMs,
            )

            magnitude > DRIFT_DEADBAND_MS -> DriftAction(
                mode = DriftMode.SPEED_ADJUST,
                playbackSpeed = if (driftMs > 0L) DRIFT_SPEED_AHEAD else DRIFT_SPEED_BEHIND,
            )

            magnitude < DRIFT_RESTORE_MS && currentSpeed != DRIFT_SPEED_NORMAL -> DriftAction(
                mode = DriftMode.NONE,
                playbackSpeed = DRIFT_SPEED_NORMAL,
            )

            else -> DriftAction(
                mode = DriftMode.NONE,
                playbackSpeed = currentSpeed,
            )
        }
    }

    private fun requireEstimate(): ClockEstimate =
        checkNotNull(currentEstimate) { "Clock estimate requested before any valid sample" }

    private fun median(values: List<Long>): Long {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            (sorted[middle - 1] + sorted[middle]) / 2L
        }
    }
}
