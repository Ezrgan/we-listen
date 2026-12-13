package app.welisten.localroom.state

/** Stable error codes handed to the protocol layer as `ERROR` messages. */
object RoomErrorCode {
    const val HOST_ONLY = "HOST_ONLY"
    const val UNKNOWN_MEMBER = "UNKNOWN_MEMBER"
    const val UNKNOWN_QUEUE_ITEM = "UNKNOWN_QUEUE_ITEM"
    const val UNKNOWN_TRACK = "UNKNOWN_TRACK"
    const val MEMBER_EXISTS = "MEMBER_EXISTS"
    const val ROOM_FULL = "ROOM_FULL"
    const val ROOM_CLOSED = "ROOM_CLOSED"
    const val INVALID_ARGUMENT = "INVALID_ARGUMENT"
    const val QUEUE_ITEM_EXISTS = "QUEUE_ITEM_EXISTS"
    const val EMPTY_QUEUE = "EMPTY_QUEUE"
    const val END_OF_QUEUE = "END_OF_QUEUE"
    const val NOTHING_PLAYING = "NOTHING_PLAYING"
}

/** Structured rejection returned by [HostRoomStateMachine]; state is never mutated on failure. */
data class RoomError(
    val code: String,
    val message: String,
)

/** Success or structured rejection of a state-machine operation. */
sealed interface RoomResult<out T> {
    data class Success<T>(val value: T) : RoomResult<T>
    data class Failure(val error: RoomError) : RoomResult<Nothing>
}

val RoomResult<*>.isSuccess: Boolean
    get() = this is RoomResult.Success

val RoomResult<*>.isFailure: Boolean
    get() = this is RoomResult.Failure

fun <T> RoomResult<T>.valueOrNull(): T? = (this as? RoomResult.Success)?.value

fun RoomResult<*>.errorOrNull(): RoomError? = (this as? RoomResult.Failure)?.error
