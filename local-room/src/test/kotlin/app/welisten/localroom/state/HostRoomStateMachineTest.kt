package app.welisten.localroom.state

import app.welisten.localroom.clock.MonotonicClock
import app.welisten.localroom.model.RoomInfo
import app.welisten.localroom.model.RoomTrackMeta
import app.welisten.localroom.model.TrackTransferStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HostRoomStateMachineTest {

    private class FakeClock(var currentMs: Long = 1_000L) : MonotonicClock {
        override fun nowMs(): Long = currentMs

        fun advance(ms: Long) {
            currentMs += ms
        }
    }

    private val roomInfo = RoomInfo(
        roomId = "room_1",
        name = "Sala de prueba",
        hostDeviceName = "Host",
        hostAddress = "192.168.1.10",
        port = 8765,
    )

    private val clock = FakeClock()
    private val machine = HostRoomStateMachine(
        roomInfo = roomInfo,
        hostId = HOST_ID,
        hostName = "Anfitrion",
        clock = clock,
    )

    private fun hash(seed: Int): String = seed.toString(16).padStart(64, '0')

    private fun track(seed: Int = 1, durationMs: Long = 180_000L): RoomTrackMeta = RoomTrackMeta(
        sha256 = hash(seed),
        title = "Cancion $seed",
        artist = "Artista",
        album = "Album",
        durationMs = durationMs,
        mimeType = "audio/mpeg",
        sizeBytes = 4_000_000L,
        hasArtwork = true,
    )

    private fun addClient(id: String = CLIENT_ID, name: String = "Cliente"): String {
        val result = machine.join(id, name)
        assertTrue("join $id failed: $result", result is RoomResult.Success)
        return id
    }

    private fun addTrack(seed: Int = 1, durationMs: Long = 180_000L): String {
        val result = machine.addToQueue(HOST_ID, track(seed, durationMs))
        assertTrue("add track failed: $result", result is RoomResult.Success)
        return (result as RoomResult.Success).value.itemId
    }

    @Test
    fun `initial state has only the host and no playback`() {
        assertEquals(1, machine.membersSnapshot.size)
        val host = machine.membersSnapshot.single()
        assertEquals(HOST_ID, host.memberId)
        assertTrue(host.isHost)
        assertTrue(machine.queueSnapshot.isEmpty())
        assertEquals(0, machine.queueVersion)
        assertNull(machine.playback)
        assertEquals(0, machine.playbackSeq)
        assertFalse(machine.isClosed)
    }

    @Test
    fun `clients can join and duplicates are rejected`() {
        val joined = machine.join(CLIENT_ID, "Cliente")
        assertTrue(joined is RoomResult.Success)

        assertEquals(2, machine.membersSnapshot.size)
        assertEquals(RoomErrorCode.MEMBER_EXISTS, machine.join(CLIENT_ID, "Cliente").errorOrNull()?.code)
    }

    @Test
    fun `room rejects new members when full`() {
        val smallRoom = HostRoomStateMachine(roomInfo, HOST_ID, "Anfitrion", clock, maxMembers = 2)
        assertTrue(smallRoom.join("c1", "Uno") is RoomResult.Success)

        val full = smallRoom.join("c2", "Dos")
        assertEquals(RoomErrorCode.ROOM_FULL, full.errorOrNull()?.code)

        assertTrue(smallRoom.leave("c1") is RoomResult.Success)
        assertTrue(smallRoom.join("c2", "Dos") is RoomResult.Success)
    }

    @Test
    fun `any member can add to the queue and version increases`() {
        addClient()
        val itemId = addTrack()

        assertEquals(1, machine.queueVersion)
        assertEquals(1, machine.queueSnapshot.size)
        assertEquals(itemId, machine.queueSnapshot.single().itemId)
    }

    @Test
    fun `duplicate track and invalid sha are rejected`() {
        addClient()
        addTrack(seed = 7)

        val duplicate = machine.addToQueue(CLIENT_ID, track(seed = 7))
        assertEquals(RoomErrorCode.QUEUE_ITEM_EXISTS, duplicate.errorOrNull()?.code)
        assertEquals(1, machine.queueVersion)

        val invalid = machine.addToQueue(CLIENT_ID, track(seed = 1).copy(sha256 = "not-a-hash"))
        assertEquals(RoomErrorCode.INVALID_ARGUMENT, invalid.errorOrNull()?.code)
        assertEquals(1, machine.queueVersion)
    }

    @Test
    fun `unknown member cannot add to the queue`() {
        val result = machine.addToQueue("ghost", track())
        assertEquals(RoomErrorCode.UNKNOWN_MEMBER, result.errorOrNull()?.code)
        assertTrue(machine.queueSnapshot.isEmpty())
    }

    @Test
    fun `client cannot remove reorder or kick`() {
        addClient()
        val first = addTrack(seed = 1)
        addTrack(seed = 2)
        val before = machine.queueSnapshot
        val versionBefore = machine.queueVersion

        assertEquals(RoomErrorCode.HOST_ONLY, machine.removeFromQueue(CLIENT_ID, first).errorOrNull()?.code)
        assertEquals(RoomErrorCode.HOST_ONLY, machine.moveQueueItem(CLIENT_ID, first, 1).errorOrNull()?.code)
        assertEquals(RoomErrorCode.HOST_ONLY, machine.kickMember(CLIENT_ID, HOST_ID).errorOrNull()?.code)

        assertEquals(before, machine.queueSnapshot)
        assertEquals(versionBefore, machine.queueVersion)
        assertEquals(2, machine.membersSnapshot.size)
    }

    @Test
    fun `client cannot control playback`() {
        addClient()
        addTrack()
        assertEquals(RoomErrorCode.HOST_ONLY, machine.play(CLIENT_ID).errorOrNull()?.code)
        assertEquals(RoomErrorCode.HOST_ONLY, machine.pause(CLIENT_ID).errorOrNull()?.code)
        assertEquals(RoomErrorCode.HOST_ONLY, machine.seek(CLIENT_ID, 1_000L).errorOrNull()?.code)
        assertEquals(RoomErrorCode.HOST_ONLY, machine.next(CLIENT_ID).errorOrNull()?.code)
        assertEquals(RoomErrorCode.HOST_ONLY, machine.previous(CLIENT_ID).errorOrNull()?.code)
        assertEquals(RoomErrorCode.HOST_ONLY, machine.closeRoom(CLIENT_ID).errorOrNull()?.code)

        assertNull(machine.playback)
        assertFalse(machine.isClosed)
    }

    @Test
    fun `host removes and reorders queue items`() {
        addClient()
        val first = addTrack(seed = 1)
        val second = addTrack(seed = 2)
        val third = addTrack(seed = 3)

        assertTrue(machine.moveQueueItem(HOST_ID, third, 0) is RoomResult.Success)
        assertEquals(listOf(third, first, second), machine.queueSnapshot.map { it.itemId })
        assertEquals(4, machine.queueVersion)

        val removed = machine.removeFromQueue(HOST_ID, first)
        assertTrue(removed is RoomResult.Success)
        assertEquals(listOf(third, second), machine.queueSnapshot.map { it.itemId })
        assertEquals(5, machine.queueVersion)
    }

    @Test
    fun `remove and reorder validate items and bounds`() {
        addClient()
        val item = addTrack()

        assertEquals(
            RoomErrorCode.UNKNOWN_QUEUE_ITEM,
            machine.removeFromQueue(HOST_ID, "missing").errorOrNull()?.code,
        )
        assertEquals(
            RoomErrorCode.INVALID_ARGUMENT,
            machine.moveQueueItem(HOST_ID, item, 5).errorOrNull()?.code,
        )
        assertEquals(1, machine.queueVersion)
    }

    @Test
    fun `track ready is tracked per member`() {
        addClient()
        val itemId = addTrack()
        val trackHash = machine.queueSnapshot.single { it.itemId == itemId }.track.sha256

        assertFalse(machine.isTrackReadyForEveryone(trackHash))
        assertEquals(RoomErrorCode.UNKNOWN_TRACK, machine.markTrackReady(CLIENT_ID, hash(99)).errorOrNull()?.code)

        assertTrue(machine.markTrackReady(CLIENT_ID, trackHash) is RoomResult.Success)
        assertFalse(machine.isTrackReadyForEveryone(trackHash))
        assertEquals(setOf(CLIENT_ID), machine.readyMembersFor(trackHash))

        assertTrue(machine.markTrackReady(HOST_ID, trackHash) is RoomResult.Success)
        assertTrue(machine.isTrackReadyForEveryone(trackHash))
    }

    @Test
    fun `leaving and kicking clean readiness`() {
        addClient("c1", "Uno")
        addClient("c2", "Dos")
        addTrack()
        val trackHash = machine.queueSnapshot.single().track.sha256
        machine.markTrackReady("c1", trackHash)
        machine.markTrackReady("c2", trackHash)

        assertTrue(machine.leave("c1") is RoomResult.Success)
        assertEquals(setOf("c2"), machine.readyMembersFor(trackHash))
        assertEquals(2, machine.membersSnapshot.size)

        assertTrue(machine.kickMember(HOST_ID, "c2") is RoomResult.Success)
        assertTrue(machine.readyMembersFor(trackHash).isEmpty())
        assertEquals(1, machine.membersSnapshot.size)
    }

    @Test
    fun `play schedules a thousand milliseconds ahead and increments sequence`() {
        addTrack()
        val state = machine.play(HOST_ID).valueOrNull()

        requireNotNull(state)
        assertEquals(clock.currentMs + 1_000L, state.anchorHostMs)
        assertEquals(1, state.playbackSeq)
        assertTrue(state.isPlaying)
        assertEquals(0L, state.positionMs)
        assertSame(state, machine.playback)
        assertEquals(1, machine.playbackSeq)
    }

    @Test
    fun `play while already playing is a no-op`() {
        addTrack()
        val started = machine.play(HOST_ID).valueOrNull()
        requireNotNull(started)

        clock.advance(500L)
        val again = machine.play(HOST_ID).valueOrNull()

        assertEquals(started, again)
        assertEquals(1, machine.playbackSeq)
        assertEquals(started.anchorHostMs, again?.anchorHostMs)
    }

    @Test
    fun `play resumes a paused current track and can target an explicit item`() {
        addClient()
        val first = addTrack(seed = 1)
        val second = addTrack(seed = 2)

        machine.play(HOST_ID)
        clock.advance(3_000L)
        val paused = machine.pause(HOST_ID).valueOrNull()
        requireNotNull(paused)
        assertFalse(paused.isPlaying)
        assertEquals(2_000L, paused.positionMs)

        val resumed = machine.play(HOST_ID).valueOrNull()
        requireNotNull(resumed)
        assertEquals(first, resumed.queueItemId)
        assertEquals(2_000L, resumed.positionMs)

        val other = machine.play(HOST_ID, queueItemId = second, positionMs = 500L).valueOrNull()
        requireNotNull(other)
        assertEquals(second, other.queueItemId)
        assertEquals(500L, other.positionMs)
    }

    @Test
    fun `play fails cleanly without queue or with unknown item`() {
        assertEquals(RoomErrorCode.EMPTY_QUEUE, machine.play(HOST_ID).errorOrNull()?.code)

        addTrack()
        assertEquals(
            RoomErrorCode.UNKNOWN_QUEUE_ITEM,
            machine.play(HOST_ID, queueItemId = "missing").errorOrNull()?.code,
        )
        assertNull(machine.playback)
    }

    @Test
    fun `playback controls require something playing`() {
        addTrack()
        assertEquals(RoomErrorCode.NOTHING_PLAYING, machine.pause(HOST_ID).errorOrNull()?.code)
        assertEquals(RoomErrorCode.NOTHING_PLAYING, machine.seek(HOST_ID, 10L).errorOrNull()?.code)
        assertEquals(RoomErrorCode.NOTHING_PLAYING, machine.next(HOST_ID).errorOrNull()?.code)
        assertEquals(RoomErrorCode.NOTHING_PLAYING, machine.previous(HOST_ID).errorOrNull()?.code)
    }

    @Test
    fun `seek clamps to the track duration and keeps playing state`() {
        addTrack(durationMs = 120_000L)
        machine.play(HOST_ID)

        val sought = machine.seek(HOST_ID, 500_000L).valueOrNull()
        requireNotNull(sought)
        assertEquals(120_000L, sought.positionMs)
        assertTrue(sought.isPlaying)
        assertEquals(clock.currentMs + 1_000L, sought.anchorHostMs)

        machine.pause(HOST_ID)
        val backwards = machine.seek(HOST_ID, -50L).valueOrNull()
        requireNotNull(backwards)
        assertEquals(0L, backwards.positionMs)
        assertFalse(backwards.isPlaying)
        assertEquals(clock.currentMs, backwards.anchorHostMs)
    }

    @Test
    fun `next and previous walk the queue`() {
        val first = addTrack(seed = 1)
        val second = addTrack(seed = 2)
        machine.play(HOST_ID)

        val next = machine.next(HOST_ID).valueOrNull()
        requireNotNull(next)
        assertEquals(second, next.queueItemId)
        assertEquals(0L, next.positionMs)

        assertEquals(RoomErrorCode.END_OF_QUEUE, machine.next(HOST_ID).errorOrNull()?.code)

        val previous = machine.previous(HOST_ID).valueOrNull()
        requireNotNull(previous)
        assertEquals(first, previous.queueItemId)
    }

    @Test
    fun `previous on the first track restarts it`() {
        val first = addTrack()
        machine.play(HOST_ID)
        machine.seek(HOST_ID, 60_000L)

        val restarted = machine.previous(HOST_ID).valueOrNull()
        requireNotNull(restarted)
        assertEquals(first, restarted.queueItemId)
        assertEquals(0L, restarted.positionMs)
        assertTrue(restarted.isPlaying)
    }

    @Test
    fun `removing the current track clears playback`() {
        val item = addTrack()
        machine.play(HOST_ID)

        machine.removeFromQueue(HOST_ID, item)

        assertNull(machine.playback)
    }

    @Test
    fun `removing a track clears its ready state`() {
        addClient()
        val item = addTrack()
        val trackHash = machine.queueSnapshot.single().track.sha256
        machine.markTrackReady(CLIENT_ID, trackHash)
        machine.markTrackReady(HOST_ID, trackHash)
        assertTrue(machine.isTrackReadyForEveryone(trackHash))

        assertTrue(machine.removeFromQueue(HOST_ID, item) is RoomResult.Success)

        assertTrue(machine.readyMembersFor(trackHash).isEmpty())
        assertFalse(machine.readyMembersByTrack.containsKey(trackHash))
    }

    @Test
    fun `host leaving closes the room`() {
        addClient()
        assertTrue(machine.leave(HOST_ID) is RoomResult.Success)
        assertTrue(machine.isClosed)
        assertEquals(RoomErrorCode.ROOM_CLOSED, machine.join("c2", "Dos").errorOrNull()?.code)
    }

    @Test
    fun `closing the room rejects further mutations`() {
        addClient()
        addTrack()
        assertTrue(machine.closeRoom(HOST_ID) is RoomResult.Success)

        assertEquals(RoomErrorCode.ROOM_CLOSED, machine.join("c2", "Dos").errorOrNull()?.code)
        assertEquals(RoomErrorCode.ROOM_CLOSED, machine.addToQueue(CLIENT_ID, track(9)).errorOrNull()?.code)
        assertEquals(RoomErrorCode.ROOM_CLOSED, machine.play(HOST_ID).errorOrNull()?.code)
        assertEquals(RoomErrorCode.ROOM_CLOSED, machine.updateMemberRtt(CLIENT_ID, 10L).errorOrNull()?.code)
        assertEquals(RoomErrorCode.ROOM_CLOSED, machine.closeRoom(HOST_ID).errorOrNull()?.code)
        assertNull(machine.playback)
    }

    @Test
    fun `member rtt updates are validated`() {
        addClient()
        assertTrue(machine.updateMemberRtt(CLIENT_ID, 42L) is RoomResult.Success)
        assertEquals(42L, machine.membersSnapshot.first { it.memberId == CLIENT_ID }.rttMs)

        assertEquals(
            RoomErrorCode.INVALID_ARGUMENT,
            machine.updateMemberRtt(CLIENT_ID, -1L).errorOrNull()?.code,
        )
        assertEquals(
            RoomErrorCode.UNKNOWN_MEMBER,
            machine.updateMemberRtt("ghost", 10L).errorOrNull()?.code,
        )
    }

    @Test
    fun `snapshot reflects members queue playback and transfer statuses`() {
        addClient()
        val item = addTrack()
        val playback = machine.play(HOST_ID).valueOrNull()
        val statuses = mapOf(hash(1) to TrackTransferStatus.Downloading(10L, 20L))

        val snapshot = machine.snapshot(statuses)

        assertEquals(roomInfo, snapshot.info)
        assertEquals(2, snapshot.members.size)
        assertEquals(listOf(item), snapshot.queue.map { it.itemId })
        assertEquals(playback, snapshot.playback)
        assertEquals(statuses, snapshot.trackStatuses)
    }

    private companion object {
        const val HOST_ID = "host"
        const val CLIENT_ID = "client_1"
    }
}
