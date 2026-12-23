package io.github.nevermore131315.llamaswapcontroller.data.llamaswap

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.serialization.Serializable

/** A numeric request field the Playground can override. [key] is the name llama.cpp uses. */
enum class PlaygroundParam(
    val key: String,
    val min: Double,
    val max: Double,
    /** Shown when the setting is first switched on; never sent while it is off. */
    val initial: String,
    val isInteger: Boolean = false,
) {
    TEMPERATURE("temperature", 0.0, 5.0, "0.7"),
    TOP_K("top_k", 0.0, 1000.0, "40", isInteger = true),
    TOP_P("top_p", 0.0, 1.0, "0.95"),
    MIN_P("min_p", 0.0, 1.0, "0.05"),
    REPEAT_PENALTY("repeat_penalty", 0.0, 2.0, "1.1"),
    PRESENCE_PENALTY("presence_penalty", -2.0, 2.0, "0.5"),
    FREQUENCY_PENALTY("frequency_penalty", -2.0, 2.0, "0.5"),
    MAX_TOKENS("max_tokens", 1.0, 1_000_000.0, "4096", isInteger = true),
    SEED("seed", 0.0, Int.MAX_VALUE.toDouble(), "42", isInteger = true),
    ;

    /** [text] as a value in range, or null. Accepts a decimal comma. */
    fun parse(text: String): Number? {
        val clean = text.trim().replace(',', '.')
        val value: Number? = if (isInteger) clean.toLongOrNull() else clean.toDoubleOrNull()
        return value?.takeIf { it.toDouble() in min..max }
    }
}

/** One override as typed. [text] is kept while [on] is false so switching back restores it. */
@Serializable
data class PlaygroundParamEntry(
    val on: Boolean = false,
    val text: String = "",
)

/** The Playground's overrides. Anything off is not sent, so the server's settings apply. */
@Serializable
data class PlaygroundParams(
    /** Keyed by [PlaygroundParam.key]. */
    val entries: Map<String, PlaygroundParamEntry> = emptyMap(),
    val systemPrompt: PlaygroundParamEntry = PlaygroundParamEntry(),
) {
    operator fun get(param: PlaygroundParam): PlaygroundParamEntry =
        entries[param.key] ?: PlaygroundParamEntry(text = param.initial)

    fun with(
        param: PlaygroundParam,
        entry: PlaygroundParamEntry,
    ): PlaygroundParams = copy(entries = entries + (param.key to entry))

    fun isInvalid(param: PlaygroundParam): Boolean = this[param].let { it.on && param.parse(it.text) == null }

    /** A switched-on setting can't be sent as typed. */
    val hasInvalid: Boolean get() = PlaygroundParam.entries.any(::isInvalid)

    val anyOn: Boolean get() = activeSystemPrompt != null || PlaygroundParam.entries.any { this[it].on }

    val activeSystemPrompt: String? get() =
        systemPrompt
            .takeIf { it.on }
            ?.text
            ?.trim()
            ?.ifEmpty { null }

    /** Request fields to send. */
    fun toRequest(): Map<String, Number> =
        PlaygroundParam.entries
            .mapNotNull { p -> this[p].takeIf { it.on }?.let { p.parse(it.text) }?.let { p.key to it } }
            .toMap()
}

interface PlaygroundParamsStore {
    fun load(): PlaygroundParams

    fun save(params: PlaygroundParams)
}

class InMemoryPlaygroundParamsStore(
    private var params: PlaygroundParams = PlaygroundParams(),
) : PlaygroundParamsStore {
    override fun load() = params

    override fun save(params: PlaygroundParams) {
        this.params = params
    }
}

class PlaygroundParamsPrefs(
    context: Context,
) : PlaygroundParamsStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("llamaswap_playground", Context.MODE_PRIVATE)

    override fun load(): PlaygroundParams =
        prefs
            .getString(KEY, null)
            ?.let { runCatching { LlamaSwapJson.decodeFromString(PlaygroundParams.serializer(), it) }.getOrNull() }
            ?: PlaygroundParams()

    override fun save(params: PlaygroundParams) =
        prefs.edit { putString(KEY, LlamaSwapJson.encodeToString(PlaygroundParams.serializer(), params)) }

    private companion object {
        const val KEY = "params"
    }
}
