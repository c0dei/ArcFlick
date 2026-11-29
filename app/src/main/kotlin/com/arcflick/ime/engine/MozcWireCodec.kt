package com.arcflick.ime.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * google/mozc の commands.proto / candidate_window.proto 向けの軽量 Protobuf ワイヤコーデック。
 * 必要なコマンド（CREATE_SESSION / SET_REQUEST / UPDATE_COMPOSITION / SUBMIT_CANDIDATE / REVERT / DELETE_SESSION）
 * と Output（id / all_candidate_words / candidate_window）のみを最小実装する。
 */
object MozcWireCodec {

  // Input.CommandType
  const val CMD_CREATE_SESSION = 1
  const val CMD_DELETE_SESSION = 2
  const val CMD_SEND_COMMAND = 5
  const val CMD_SYNC_DATA = 8
  const val CMD_CLEAR_USER_HISTORY = 11
  const val CMD_CLEAR_USER_PREDICTION = 12
  const val CMD_SET_REQUEST = 17

  // SessionCommand.CommandType
  const val SESSION_REVERT = 1
  const val SESSION_SUBMIT = 2
  const val SESSION_SUBMIT_CANDIDATE = 7
  const val SESSION_RESET_CONTEXT = 10
  const val SESSION_UPDATE_COMPOSITION = 26

  // Request.SpecialRomanjiTable
  const val TABLE_FLICK_TO_HIRAGANA = 13

  data class MozcCandidate(
    val id: Int,
    val index: Int,
    val value: String,
    val key: String = "",
  )

  data class MozcOutput(
    val sessionId: Long = 0L,
    val candidates: List<MozcCandidate> = emptyList(),
  )

  fun encodeCreateSession(): ByteArray {
    val input = ProtoWriter().apply {
      writeVarintField(1, CMD_CREATE_SESSION.toLong())
    }.toByteArray()
    return wrapCommand(input)
  }

  fun encodeDeleteSession(sessionId: Long): ByteArray {
    val input = ProtoWriter().apply {
      writeVarintField(1, CMD_DELETE_SESSION.toLong())
      writeVarintField(2, sessionId)
    }.toByteArray()
    return wrapCommand(input)
  }

  fun encodeSetMobileRequest(sessionId: Long, incognitoMode: Boolean = false): ByteArray {
    val request = ProtoWriter().apply {
      writeVarintField(1, 1L) // zero_query_suggestion = true
      writeVarintField(2, 1L) // mixed_conversion = true
      writeVarintField(4, TABLE_FLICK_TO_HIRAGANA.toLong()) // special_romanji_table
      writeVarintField(10, 1L) // auto_partial_suggestion = true
      writeVarintField(23, if (incognitoMode) 1L else 0L) // is_incognito_mode
    }.toByteArray()

    val input = ProtoWriter().apply {
      writeVarintField(1, CMD_SET_REQUEST.toLong())
      writeVarintField(2, sessionId)
      writeBytesField(9, request)
    }.toByteArray()
    return wrapCommand(input)
  }

  fun encodeSimpleCommand(commandType: Int, sessionId: Long = 0L): ByteArray {
    val input = ProtoWriter().apply {
      writeVarintField(1, commandType.toLong())
      if (sessionId != 0L) {
        writeVarintField(2, sessionId)
      }
    }.toByteArray()
    return wrapCommand(input)
  }

  fun encodeUpdateComposition(sessionId: Long, reading: String): ByteArray {
    val event = ProtoWriter().apply {
      writeStringField(1, reading) // composition_string
      writeDoubleField(2, 1.0) // probability
    }.toByteArray()

    val sessionCmd = ProtoWriter().apply {
      writeVarintField(1, SESSION_UPDATE_COMPOSITION.toLong())
      writeBytesField(11, event) // composition_events
    }.toByteArray()

    val input = ProtoWriter().apply {
      writeVarintField(1, CMD_SEND_COMMAND.toLong())
      writeVarintField(2, sessionId)
      writeBytesField(4, sessionCmd)
    }.toByteArray()
    return wrapCommand(input)
  }

  fun encodeSubmitCandidate(sessionId: Long, candidateId: Int): ByteArray {
    val sessionCmd = ProtoWriter().apply {
      writeVarintField(1, SESSION_SUBMIT_CANDIDATE.toLong())
      writeVarintField(2, candidateId.toLong())
    }.toByteArray()

    val input = ProtoWriter().apply {
      writeVarintField(1, CMD_SEND_COMMAND.toLong())
      writeVarintField(2, sessionId)
      writeBytesField(4, sessionCmd)
    }.toByteArray()
    return wrapCommand(input)
  }

  fun encodeSessionCommand(sessionId: Long, sessionCommandType: Int): ByteArray {
    val sessionCmd = ProtoWriter().apply {
      writeVarintField(1, sessionCommandType.toLong())
    }.toByteArray()

    val input = ProtoWriter().apply {
      writeVarintField(1, CMD_SEND_COMMAND.toLong())
      writeVarintField(2, sessionId)
      writeBytesField(4, sessionCmd)
    }.toByteArray()
    return wrapCommand(input)
  }

  private fun wrapCommand(inputBytes: ByteArray): ByteArray {
    return ProtoWriter().apply {
      writeBytesField(1, inputBytes) // Command.input = 1
    }.toByteArray()
  }

  fun decodeCommandOutput(bytes: ByteArray): MozcOutput {
    val reader = ProtoReader(bytes)
    while (reader.hasRemaining()) {
      val tag = reader.readVarint()
      val fieldNumber = (tag ushr 3).toInt()
      val wireType = (tag and 0x7L).toInt()
      if (fieldNumber == 2 && wireType == 2) {
        return decodeOutput(reader.readLengthDelimited())
      } else {
        reader.skipField(wireType)
      }
    }
    return MozcOutput()
  }

  private fun decodeOutput(bytes: ByteArray): MozcOutput {
    var sessionId = 0L
    val candidates = mutableListOf<MozcCandidate>()
    val reader = ProtoReader(bytes)
    while (reader.hasRemaining()) {
      val tag = reader.readVarint()
      val fieldNumber = (tag ushr 3).toInt()
      val wireType = (tag and 0x7L).toInt()
      when {
        fieldNumber == 1 && wireType == 0 -> {
          sessionId = reader.readVarint()
        }
        fieldNumber == 14 && wireType == 2 -> {
          // Output.all_candidate_words (CandidateList)
          candidates.clear()
          candidates.addAll(decodeCandidateList(reader.readLengthDelimited()))
        }
        else -> reader.skipField(wireType)
      }
    }
    return MozcOutput(sessionId = sessionId, candidates = candidates)
  }

  private fun decodeCandidateList(bytes: ByteArray): List<MozcCandidate> {
    val list = mutableListOf<MozcCandidate>()
    val reader = ProtoReader(bytes)
    while (reader.hasRemaining()) {
      val tag = reader.readVarint()
      val fieldNumber = (tag ushr 3).toInt()
      val wireType = (tag and 0x7L).toInt()
      if (fieldNumber == 2 && wireType == 2) {
        val word = decodeCandidateWord(reader.readLengthDelimited())
        if (word.value.isNotEmpty()) {
          list.add(word)
        }
      } else {
        reader.skipField(wireType)
      }
    }
    return list
  }

  private fun decodeCandidateWord(bytes: ByteArray): MozcCandidate {
    var id = 0
    var index = 0
    var key = ""
    var value = ""
    val reader = ProtoReader(bytes)
    while (reader.hasRemaining()) {
      val tag = reader.readVarint()
      val fieldNumber = (tag ushr 3).toInt()
      val wireType = (tag and 0x7L).toInt()
      when {
        fieldNumber == 1 && wireType == 0 -> id = reader.readVarint().toInt()
        fieldNumber == 2 && wireType == 0 -> index = reader.readVarint().toInt()
        fieldNumber == 3 && wireType == 2 -> key = reader.readString()
        fieldNumber == 4 && wireType == 2 -> value = reader.readString()
        else -> reader.skipField(wireType)
      }
    }
    return MozcCandidate(id = id, index = index, value = value, key = key)
  }

  private class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun writeVarintField(fieldNumber: Int, value: Long) {
      writeVarint(((fieldNumber.toLong()) shl 3) or 0L)
      writeVarint(value)
    }

    fun writeDoubleField(fieldNumber: Int, value: Double) {
      writeVarint(((fieldNumber.toLong()) shl 3) or 1L)
      val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
      buf.putDouble(value)
      out.write(buf.array())
    }

    fun writeBytesField(fieldNumber: Int, bytes: ByteArray) {
      writeVarint(((fieldNumber.toLong()) shl 3) or 2L)
      writeVarint(bytes.size.toLong())
      out.write(bytes)
    }

    fun writeStringField(fieldNumber: Int, value: String) {
      writeBytesField(fieldNumber, value.toByteArray(Charsets.UTF_8))
    }

    private fun writeVarint(v: Long) {
      var x = v
      while ((x and 0x7FL.inv()) != 0L) {
        out.write(((x and 0x7FL) or 0x80L).toInt())
        x = x ushr 7
      }
      out.write((x and 0x7FL).toInt())
    }

    fun toByteArray(): ByteArray = out.toByteArray()
  }

  private class ProtoReader(private val data: ByteArray) {
    private var pos = 0

    fun hasRemaining(): Boolean = pos < data.size

    fun readVarint(): Long {
      var result = 0L
      var shift = 0
      while (pos < data.size && shift < 64) {
        val b = data[pos++].toInt() and 0xFF
        result = result or ((b and 0x7F).toLong() shl shift)
        if ((b and 0x80) == 0) return result
        shift += 7
      }
      return result
    }

    fun readLengthDelimited(): ByteArray {
      val len = readVarint().toInt().coerceAtLeast(0)
      val end = (pos + len).coerceAtMost(data.size)
      val slice = data.copyOfRange(pos, end)
      pos = end
      return slice
    }

    fun readString(): String = String(readLengthDelimited(), Charsets.UTF_8)

    fun skipField(wireType: Int) {
      when (wireType) {
        0 -> readVarint()
        1 -> pos = (pos + 8).coerceAtMost(data.size)
        2 -> {
          val len = readVarint().toInt().coerceAtLeast(0)
          pos = (pos + len).coerceAtMost(data.size)
        }
        3 -> {
          // Proto2 group: skip until matching end-group (wireType == 4)
          while (hasRemaining()) {
            val tag = readVarint()
            val innerWire = (tag and 0x7L).toInt()
            if (innerWire == 4) break
            skipField(innerWire)
          }
        }
        4 -> Unit
        5 -> pos = (pos + 4).coerceAtMost(data.size)
        else -> pos = data.size
      }
    }
  }
}
