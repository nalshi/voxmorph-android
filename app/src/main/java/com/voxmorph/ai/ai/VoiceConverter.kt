package com.voxmorph.ai.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import ai.onnxruntime.providers.NNAPIFlags
import android.content.Context
import android.net.Uri
import android.util.Log
import com.voxmorph.ai.audio.NativeAudioEngine
import com.voxmorph.ai.data.AiModelState
import com.voxmorph.ai.data.AudioParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.FloatBuffer
import java.util.EnumSet
import kotlin.math.pow

/**
 * Real-time ONNX Runtime Mobile voice conversion pipeline.
 *
 * - Prefers Snapdragon NNAPI Execution Provider (Adreno 730 GPU / Hexagon DSP delegate).
 * - Gracefully falls back to multi-threaded CPU/XNNPACK if a model op is unsupported by NNAPI.
 * - Supports user-imported quantized RVC-lite / So-VITS-SVC `.onnx` models via SAF URI.
 * - When no `.onnx` model is loaded, automatically keeps the zero-latency C++ Oboe DSP engine active.
 */
class VoiceConverter(private val context: Context) {

    companion object {
        private const val TAG = "VoiceConverter"
        private const val MODELS_DIR = "onnx_models"
        private const val CHUNK_FRAMES_48K = 1024 // ~21.3ms chunk window
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pitchTracker = PitchTracker()
    private val postProcessor = PostProcessor(48000)

    private val _modelState = MutableStateFlow(AiModelState())
    val modelState: StateFlow<AiModelState> = _modelState.asStateFlow()

    @Volatile
    private var ortEnv: OrtEnvironment? = null

    @Volatile
    private var ortSession: OrtSession? = null

    @Volatile
    private var currentParams = AudioParameters()

    @Volatile
    private var latestF0Hz = 0f

    private var inferenceJob: Job? = null
    private var activeProviderLabel = "C++ NEON / Oboe"

    fun updateParameters(params: AudioParameters) {
        currentParams = params
    }

    fun getLatestF0Hz(): Float = latestF0Hz

    /**
     * Copies a user-selected `.onnx` file into app-private storage and initializes an
     * NNAPI-accelerated OrtSession.
     */
    suspend fun loadModelFromUri(uri: Uri, displayName: String? = null): Result<String> {
        return runCatching {
            val modelsDir = File(context.filesDir, MODELS_DIR).apply { mkdirs() }
            val safeName = (displayName ?: "custom_voice.onnx")
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .let { if (it.endsWith(".onnx", true)) it else "$it.onnx" }

            val targetFile = File(modelsDir, safeName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("Cannot open selected model stream.")

            loadModelFile(targetFile)
            safeName
        }.onFailure { err ->
            Log.e(TAG, "Failed to import ONNX model", err)
            _modelState.update {
                it.copy(
                    loaded = false,
                    executionProvider = "C++ NEON / Oboe",
                    statusMessage = "Model load failed: ${err.message}"
                )
            }
            NativeAudioEngine.setAiBridgeEnabled(false)
        }
    }

    fun loadModelFile(modelFile: File) {
        closeSession()
        require(modelFile.exists() && modelFile.length() > 0L) { "Model file is empty or missing." }

        val env = ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }

        // First try Snapdragon NNAPI hardware acceleration (FP16 enabled for Adreno/Hexagon throughput).
        var session: OrtSession? = null
        var providerName = "NNAPI (Snapdragon DSP/GPU)"
        try {
            val nnapiOpts = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(2)
                val flags = EnumSet.of(NNAPIFlags.USE_FP16)
                addNnapi(flags)
            }
            session = env.createSession(modelFile.absolutePath, nnapiOpts)
        } catch (t: Throwable) {
            Log.w(TAG, "NNAPI session creation failed, falling back to CPU/XNNPACK: ${t.message}")
            providerName = "CPU / ARM NEON"
            val cpuOpts = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(4)
                setInterOpNumThreads(1)
            }
            session = env.createSession(modelFile.absolutePath, cpuOpts)
        }

        ortSession = session
        activeProviderLabel = providerName
        postProcessor.reset()
        pitchTracker.reset()

        val inputSummary = session?.inputNames?.joinToString() ?: "none"
        val outputSummary = session?.outputNames?.joinToString() ?: "none"
        Log.i(TAG, "Loaded ONNX model '${modelFile.name}' via $providerName (in=[$inputSummary], out=[$outputSummary])")

        _modelState.update {
            it.copy(
                loaded = true,
                modelName = modelFile.name,
                executionProvider = providerName,
                statusMessage = "Loaded ($providerName). Inputs: $inputSummary"
            )
        }

        NativeAudioEngine.setAiBridgeEnabled(true)
    }

    fun unloadModelToDspFallback() {
        closeSession()
        NativeAudioEngine.setAiBridgeEnabled(false)
        _modelState.update {
            AiModelState(
                loaded = false,
                modelName = "Built-in Studio DSP",
                executionProvider = "C++ NEON / Oboe",
                lastInferenceMs = 0f,
                statusMessage = "Switched back to zero-latency native C++ DSP."
            )
        }
    }

    /**
     * Starts the background worker pulling pre-processed PCM chunks from the lock-free
     * ring buffer, tracking F0 pitch, and running ONNX inference whenever a model is loaded.
     */
    fun startWorker() {
        if (inferenceJob?.isActive == true) return

        inferenceJob = scope.launch {
            val pcmBuffer = FloatArray(CHUNK_FRAMES_48K)

            while (isActive) {
                val pulled = NativeAudioEngine.pullPreprocessedPcm(pcmBuffer, CHUNK_FRAMES_48K)
                if (pulled < 256) {
                    delay(4)
                    continue
                }

                val activeChunk = if (pulled == pcmBuffer.size) pcmBuffer else pcmBuffer.copyOf(pulled)

                // Track fundamental pitch (F0) for telemetry & RVC-lite pitch conditioning.
                latestF0Hz = pitchTracker.estimateF0(activeChunk, 48000)

                val session = ortSession
                if (session != null) {
                    val startNs = System.nanoTime()
                    val converted = runCatching {
                        runOnnxInference(session, activeChunk, currentParams, latestF0Hz)
                    }.getOrElse { err ->
                        Log.w(TAG, "Inference step error: ${err.message}")
                        activeChunk
                    }

                    val polished = postProcessor.processChunk(converted, currentParams.formantSmoothness)
                    NativeAudioEngine.pushAiConvertedPcm(polished, polished.size)

                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f
                    _modelState.update {
                        it.copy(
                            lastInferenceMs = it.lastInferenceMs * 0.7f + elapsedMs * 0.3f,
                            executionProvider = activeProviderLabel
                        )
                    }
                } else {
                    delay(8)
                }
            }
        }
    }

    fun stopWorker() {
        inferenceJob?.cancel()
        inferenceJob = null
        latestF0Hz = 0f
    }

    private fun runOnnxInference(
        session: OrtSession,
        audioChunk: FloatArray,
        params: AudioParameters,
        f0Hz: Float
    ): FloatArray {
        val env = ortEnv ?: return audioChunk
        val tensorsToClose = ArrayList<OnnxTensor>(3)

        return try {
            val feeds = LinkedHashMap<String, OnnxTensor>()
            val shiftRatio = 2.0.pow(params.pitchSemitones / 12.0).toFloat()
            val shiftedF0 = (f0Hz * shiftRatio).coerceIn(0f, 900f)

            for ((name, nodeInfo) in session.inputInfo) {
                val tensorInfo = nodeInfo.info as? TensorInfo ?: continue
                val shape = tensorInfo.shape
                val lowerName = name.lowercase()

                val tensor = when {
                    lowerName.contains("f0") || lowerName.contains("pitch") -> {
                        val size = if (shape.isNotEmpty() && shape.last() > 0) shape.last().toInt() else 1
                        val f0Data = FloatArray(size) { shiftedF0 }
                        val resolvedShape = shape.mapIndexed { idx, dim ->
                            if (dim > 0) dim else if (idx == shape.lastIndex) size.toLong() else 1L
                        }.toLongArray()
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(f0Data), resolvedShape)
                    }
                    lowerName.contains("len") || lowerName.contains("length") -> {
                        OnnxTensor.createTensor(env, longArrayOf(audioChunk.size.toLong()))
                    }
                    else -> {
                        // Primary waveform input: adapt dynamically to [N], [1, N], or [1, 1, N].
                        val resolvedShape = when (shape.size) {
                            1 -> longArrayOf(audioChunk.size.toLong())
                            2 -> longArrayOf(1L, audioChunk.size.toLong())
                            else -> longArrayOf(1L, 1L, audioChunk.size.toLong())
                        }
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(audioChunk), resolvedShape)
                    }
                }
                tensorsToClose.add(tensor)
                feeds[name] = tensor
            }

            session.run(feeds).use { results ->
                val outValue = results.firstOrNull()?.value?.value
                flattenOutput(outValue, audioChunk.size) ?: audioChunk
            }
        } finally {
            tensorsToClose.forEach { runCatching { it.close() } }
        }
    }

    private fun flattenOutput(value: Any?, targetLen: Int): FloatArray? {
        val raw: FloatArray = when (value) {
            is FloatArray -> value
            is Array<*> -> {
                val first = value.firstOrNull()
                when (first) {
                    is FloatArray -> first
                    is Array<*> -> (first.firstOrNull() as? FloatArray)
                    else -> null
                }
            }
            else -> null
        } ?: return null

        return if (raw.size == targetLen) {
            raw
        } else {
            val out = FloatArray(targetLen)
            raw.copyInto(out, endIndex = minOf(raw.size, targetLen))
            out
        }
    }

    private fun closeSession() {
        runCatching { ortSession?.close() }
        ortSession = null
    }

    fun release() {
        stopWorker()
        closeSession()
        runCatching { ortEnv?.close() }
        ortEnv = null
    }
}
