package app.welisten.localroom.protocol

import app.welisten.localroom.model.PlaybackState
import app.welisten.localroom.model.QueueItem
import app.welisten.localroom.model.RoomInfo
import app.welisten.localroom.model.RoomMember
import app.welisten.localroom.model.RoomTrackMeta
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class RoomProtocolCodecTest {

    private val hash = "a".repeat(64)

    private val track = RoomTrackMeta(
        sha256 = hash,
        title = "Cancion",
        artist = "Artista",
        album = null,
        durationMs = 210_000L,
        mimeType = "audio/mpeg",
        sizeBytes = 5_000_000L,
        hasArtwork = true,
    )

    private val queueItem = QueueItem(
        itemId = "q_1",
        track = track,
        addedByMemberId = "m_1",
        addedByName = "Cliente",
        addedAtHostMs = 123_456L,
    )

    private val roomInfo = RoomInfo(
        roomId = "room_1",
        name = "Sala",
        hostDeviceName = "Host",
        hostAddress = "192.168.1.10",
        port = 8765,
        protocolVersion = 1,
    )

    private val hostMember = RoomMember(
        memberId = "host",
        name = "Anfitrion",
        isHost = true,
        isConnected = true,
        rttMs = 0L,
    )

    private val clientMember = RoomMember(
        memberId = "m_1",
        name = "Cliente",
        isHost = false,
        isConnected = true,
        rttMs = 25L,
    )

    private val playback = PlaybackState(
        queueItemId = "q_1",
        trackHash = hash,
        isPlaying = true,
        positionMs = 5_000L,
        anchorHostMs = 100_000L,
        playbackSeq = 3,
    )

    private fun assertRoundTrip(message: WsMessage) {
        val decoded = RoomProtocolCodec.decode(RoomProtocolCodec.encode(message))
        assertEquals(message, decoded)
        assertEquals(message.type, decoded.type)
    }

    @Test
    fun `client to host messages round trip`() {
        assertRoundTrip(PingMessage(seq = 12L, t1 = 100_500L))
        assertRoundTrip(QueueAddMessage(trackHash = hash, meta = track))
        assertRoundTrip(TrackReadyMessage(trackHash = hash))
        assertRoundTrip(LeaveMessage)
    }

    @Test
    fun `host to client messages round trip`() {
        assertRoundTrip(
            WelcomeMessage(
                roomInfo = roomInfo,
                members = listOf(hostMember, clientMember),
                queue = listOf(queueItem),
                playbackState = playback,
                readyByTrack = mapOf(hash to setOf("host", "m_1")),
            ),
        )
        assertRoundTrip(
            WelcomeMessage(
                roomInfo = roomInfo,
                members = listOf(hostMember),
                queue = emptyList(),
                playbackState = null,
                readyByTrack = emptyMap(),
            ),
        )
        assertRoundTrip(PongMessage(seq = 12L, t1 = 100_500L, t2 = 100_520L, t3 = 100_521L))
        assertRoundTrip(QueueUpdatedMessage(version = 7, queue = listOf(queueItem)))
        assertRoundTrip(MemberUpdatedMessage(members = listOf(hostMember, clientMember)))
        assertRoundTrip(
            PlayScheduledMessage(
                queueItemId = "q_1",
                trackHash = hash,
                positionMs = 0L,
                startAtHostMs = 501_500L,
                playbackSeq = 4,
            ),
        )
        assertRoundTrip(PauseAtMessage(positionMs = 42_310L, atHostMs = 543_810L, playbackSeq = 5))
        assertRoundTrip(
            SeekScheduledMessage(
                positionMs = 90_000L,
                startAtHostMs = 550_000L,
                isPlaying = true,
                playbackSeq = 6,
            ),
        )
        assertRoundTrip(
            SyncHeartbeatMessage(
                queueItemId = "q_1",
                positionMs = 64_100L,
                hostNowMs = 565_600L,
                isPlaying = true,
                playbackSeq = 4,
            ),
        )
        assertRoundTrip(ErrorMessage(code = "HOST_ONLY", message = "Only the Host can do that"))
        assertRoundTrip(RoomClosedMessage(reason = "host_closed"))
    }

    @Test
    fun `queue add keeps the hash outside of the metadata on the wire`() {
        val json = JSONObject(RoomProtocolCodec.encode(QueueAddMessage(trackHash = hash, meta = track)))

        assertEquals(hash, json.getJSONObject("payload").getString("trackHash"))
        assertFalse(json.getJSONObject("payload").getJSONObject("meta").has("sha256"))
    }

    @Test
    fun `queue add decodes the documented metadata without sha256`() {
        val payload = JSONObject()
            .put("trackHash", hash)
            .put(
                "meta",
                JSONObject()
                    .put("title", "Cancion")
                    .put("artist", "Artista")
                    .put("album", JSONObject.NULL)
                    .put("durationMs", 210_000L)
                    .put("mimeType", "audio/mpeg")
                    .put("sizeBytes", 5_000_000L)
                    .put("hasArtwork", true),
            )

        val decoded = RoomProtocolCodec.decode(
            JSONObject().put("type", MessageType.QUEUE_ADD).put("payload", payload).toString(),
        )

        assertEquals(QueueAddMessage(trackHash = hash, meta = track), decoded)
    }

    @Test
    fun `wire shape uses the type and payload envelope`() {
        val json = JSONObject(RoomProtocolCodec.encode(PingMessage(seq = 1L, t1 = 2L)))

        // org.json no garantiza orden de claves, así que validamos la forma del sobre
        // sin depender del orden de serialización.
        assertEquals(2, json.length())
        assertEquals("PING", json.getString("type"))
        val payload = json.getJSONObject("payload")
        assertEquals(2, payload.length())
        assertEquals(1L, payload.getLong("seq"))
        assertEquals(2L, payload.getLong("t1"))
    }

    @Test
    fun `http join request round trips`() {
        val request = JoinRequest(pin = "4821", deviceName = "Galaxy A12", protocolVersion = 1)
        assertEquals(request, RoomProtocolCodec.decodeJoinRequest(RoomProtocolCodec.encodeJoinRequest(request)))
    }

    @Test
    fun `http join response round trips`() {
        val response = JoinResponse(memberId = "m_1", sessionToken = "0".repeat(32), room = roomInfo)
        assertEquals(response, RoomProtocolCodec.decodeJoinResponse(RoomProtocolCodec.encodeJoinResponse(response)))
    }

    @Test
    fun `malformed json and unknown types are rejected`() {
        assertFails { RoomProtocolCodec.decode("{not json") }
        assertFails { RoomProtocolCodec.decode("""{"type":"UNKNOWN","payload":{}}""") }
        assertFails { RoomProtocolCodec.decode("""{"type":"PING"}""") }
        assertFails { RoomProtocolCodec.decode("""{"payload":{}}""") }
        assertFails { RoomProtocolCodec.decode("""{"type":"PING","payload":{}}""") }
    }

    private fun assertFails(block: () -> Unit) {
        try {
            block()
            fail("Expected ProtocolException")
        } catch (expected: ProtocolException) {
            // esperado
        }
    }
}
