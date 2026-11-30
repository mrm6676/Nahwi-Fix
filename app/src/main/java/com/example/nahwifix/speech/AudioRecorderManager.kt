package com.example.nahwifix.speech

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class RecordedAudioData(
    val bytes: ByteArray,
    val mimeType: String,
    val durationSeconds: Int
)

/**
 * Manages microphone audio capture into a compact AAC (.m4a) file for Gemini audio transcription.
 */
class AudioRecorderManager(private val context: Context) {

    companion object {
        private const val TAG = "AudioRecorderManager"
        const val MAX_AUDIO_BYTES = 18L * 1024L * 1024L // Keep safely under 20 MB inline payload limit
        const val MIME_TYPE_MP4 = "audio/mp4"
    }

    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var timerJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSeconds: StateFlow<Int> = _recordingSeconds.asStateFlow()

    fun startRecording(onMaxSizeReached: (() -> Unit)? = null): Result<Unit> {
        if (_isRecording.value) {
            return Result.success(Unit)
        }

        cleanupRecorderAndFile()

        val tempFile = File(context.cacheDir, "nahwifix_rec_${System.currentTimeMillis()}.m4a")
        outputFile = tempFile

        return try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(64000)
                setMaxFileSize(MAX_AUDIO_BYTES)
                setOutputFile(tempFile.absolutePath)
                setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) {
                        Log.w(TAG, "Max audio file size reached; notifying caller to finalize.")
                        onMaxSizeReached?.invoke()
                    }
                }
                prepare()
                start()
            }

            mediaRecorder = recorder
            _isRecording.value = true
            _recordingSeconds.value = 0
            startTimer()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start audio recording", e)
            cleanupRecorderAndFile()
            Result.failure(e)
        }
    }

    fun stopAndReadBytes(): Result<RecordedAudioData> {
        val recorder = mediaRecorder
        val file = outputFile
        val duration = _recordingSeconds.value

        timerJob?.cancel()
        timerJob = null
        _isRecording.value = false

        if (recorder == null || file == null) {
            cleanupRecorderAndFile()
            return Result.failure(IllegalStateException("No active audio recording"))
        }

        return try {
            try {
                recorder.stop()
            } catch (e: RuntimeException) {
                Log.w(TAG, "MediaRecorder stop threw RuntimeException (recording too short)", e)
                return Result.failure(IllegalStateException("Recording was too short. Please speak for at least 1 second."))
            } finally {
                try {
                    recorder.reset()
                } catch (_: Exception) {
                }
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                mediaRecorder = null
            }

            if (!file.exists() || file.length() == 0L) {
                return Result.failure(IllegalStateException("Recorded audio file is empty"))
            }

            val bytes = file.readBytes()
            if (bytes.isEmpty()) {
                return Result.failure(IllegalStateException("Recorded audio data is empty"))
            }

            Result.success(
                RecordedAudioData(
                    bytes = bytes,
                    mimeType = MIME_TYPE_MP4,
                    durationSeconds = duration
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to finalize recorded audio", e)
            Result.failure(e)
        } finally {
            try {
                file.delete()
            } catch (_: Exception) {
            }
            outputFile = null
            _recordingSeconds.value = 0
        }
    }

    fun cancelRecording() {
        timerJob?.cancel()
        timerJob = null
        _isRecording.value = false
        _recordingSeconds.value = 0
        cleanupRecorderAndFile()
    }

    fun release() {
        cancelRecording()
        scope.cancel()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && _isRecording.value) {
                delay(1000L)
                if (_isRecording.value) {
                    _recordingSeconds.value += 1
                }
            }
        }
    }

    private fun cleanupRecorderAndFile() {
        mediaRecorder?.let { rec ->
            try {
                rec.stop()
            } catch (_: Exception) {
            }
            try {
                rec.reset()
            } catch (_: Exception) {
            }
            try {
                rec.release()
            } catch (_: Exception) {
            }
        }
        mediaRecorder = null

        outputFile?.let { file ->
            try {
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
        }
        outputFile = null
    }
}
